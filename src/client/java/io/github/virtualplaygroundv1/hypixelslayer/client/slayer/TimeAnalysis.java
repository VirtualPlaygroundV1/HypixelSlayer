package io.github.virtualplaygroundv1.hypixelslayer.client.slayer;

import io.github.virtualplaygroundv1.hypixelslayer.HypixelSlayer;
import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;
import io.github.virtualplaygroundv1.hypixelslayer.client.bosshelp.BossHelper;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerOptions;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.Format;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Zeitanalyse: teilt jeden eigenen Boss-Kampf in Phasen auf (Schaden, kein Schaden, Hitshield, Laser, Welpen, Chiefs,
 * Eier, Dämonen, Thermonuclear …) und vergleicht die letzten 50 Kills mit deinen 10 schnellsten: "Wo verlierst du Zeit?".
 * Die Phasen liefert die Boss-Hilfe ({@link BossHelper#ownPhase()}), gezählt wird jeden Tick.
 * "Kein Schaden" = der Boss ist angreifbar, aber sein Leben sinkt seit über 1,5 s nicht.
 * Gespeichert in config/hypixelslayer_timeanalysis.json.
 */
public final class TimeAnalysis {
	private TimeAnalysis() {}

	public static final int RECENT = 50;
	public static final int TOP = 10;
	/** So lange (ns) darf das Leben in der Schadens-Phase gleich bleiben, bevor es als "kein Schaden" zählt. */
	private static final long IDLE_NS = 1_500_000_000L;

	public enum Phase {
		DAMAGE("Schaden", "Damage", 0xFF4ADE80),
		IDLE("Kein Schaden", "No damage", 0xFFFF4D5E),
		SHIELD("Hitshield", "Hit shield", 0xFFE879F9),
		LASER("Laser", "Laser", 0xFFC77DFF),
		PUPS("Welpen", "Pups", 0xFFFFB547),
		CHIEFS("Chiefs", "Chiefs", 0xFFFFD84D),
		EGGS("Eier", "Eggs", 0xFFFF8A00),
		DEMONS("Dämonen", "Demons", 0xFFFF6B3D),
		THERMO("Thermonuclear", "Thermonuclear", 0xFFFF2E4D),
		GONE("Boss weg", "Boss gone", 0xFF7A8494),
		OTHER("Sonstiges", "Other", 0xFF4A5260);

		private final String de, en;
		public final int color;

		Phase(String de, String en, int color) {
			this.de = de;
			this.en = en;
			this.color = color;
		}

		public String label() {
			return Lang.t(de, en);
		}

		/** Phasen, in denen der Boss nicht angreifbar ist (Hypixel-Mechanik, nicht dein Fehler). */
		public boolean mechanic() {
			return this != DAMAGE && this != IDLE && this != OTHER;
		}
	}

	/** Ein analysierter Kill. */
	public static final class Fight {
		public double total;
		/** Phase (Name des Enums) → Sekunden. */
		public Map<String, Double> phases = new LinkedHashMap<>();
		/** Abgezogenes Boss-Leben (Summe aller Treffer, soweit vom Schild ablesbar). */
		public double damage;
		public long at;

		public double get(Phase p) {
			Double d = phases.get(p.name());
			return d != null ? d : 0;
		}

		/** Schaden pro Sekunde in der Zeit, in der du wirklich Schaden gemacht hast. */
		public double dps() {
			double t = get(Phase.DAMAGE);
			return t > 0.5 && damage > 0 ? damage / t : -1;
		}
	}

	public static final class Stats {
		/** Letzte analysierte Kills, ältester zuerst. */
		public List<Fight> recent = new ArrayList<>();
	}

	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("hypixelslayer_timeanalysis.json");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Map<String, Stats> stats = new LinkedHashMap<>();

	// Laufender Kampf
	private static boolean active;
	private static String category;
	private static final Map<Phase, Long> acc = new EnumMap<>(Phase.class);
	private static long lastNs, lastHpChangeNs;
	private static long lastHp = -1;
	private static int lastPlate = -1;
	private static double damage;
	private static Phase lastPhase;

	// ------------------------------------------------------------------ Aufzeichnen

	/** Boss gespawnt (von {@link SlayerTracker}). */
	static void start(String cat) {
		active = cat != null && SlayerConfig.get(SlayerOptions.TA_ENABLED);
		if (!active) return;
		category = cat;
		acc.clear();
		lastNs = lastHpChangeNs = System.nanoTime();
		lastHp = -1;
		lastPlate = -1;
		damage = 0;
		lastPhase = null;
	}

	/** Quest abgebrochen oder fehlgeschlagen. */
	static void abort() {
		active = false;
	}

	public static void tick() {
		if (!active) return;
		long now = System.nanoTime();
		// Bei Rucklern höchstens 1 s pro Tick zählen
		long dt = Math.min(now - lastNs, 1_000_000_000L);
		lastNs = now;
		Phase p = BossHelper.ownPhase();
		long[] hp = BossHelper.ownHp();
		if (hp != null) {
			int plate = (int) hp[0];
			long cur = hp[1];
			if (plate == lastPlate && lastHp >= 0 && cur >= 0 && cur < lastHp) {
				damage += lastHp - cur;
				lastHpChangeNs = now;
			}
			if (plate != lastPlate) lastHpChangeNs = now;
			lastPlate = plate;
			lastHp = cur;
		}
		// Neue Schadens-Phase (nach Laser, Welpen …): erst ab jetzt zählt "kein Schaden"
		if (p == Phase.DAMAGE && lastPhase != Phase.DAMAGE && lastPhase != Phase.IDLE) lastHpChangeNs = now;
		if (p == Phase.DAMAGE && now - lastHpChangeNs > IDLE_NS) p = Phase.IDLE;
		if (p != lastPhase && debug()) HypixelSlayer.LOGGER.info("[Zeitanalyse] Phase: {}", p.label());
		lastPhase = p;
		acc.merge(p, dt, Long::sum);
	}

	/** Boss besiegt (von {@link SlayerTracker}): Kampf speichern und je nach Einstellung im Chat zeigen. */
	static void finish(String cat, double seconds) {
		if (!active) return;
		active = false;
		if (seconds <= 0 || cat == null || !cat.equals(category)) return;
		double sum = 0;
		for (long ns : acc.values()) sum += ns / 1e9;
		// Kampf nur teilweise gesehen (z. B. erst später dazugekommen): nicht werten
		if (sum < seconds * 0.6) {
			if (debug()) HypixelSlayer.LOGGER.info(String.format(Locale.GERMAN, "[Zeitanalyse] Nicht gewertet: nur %.1f von %.1f s gesehen", sum, seconds));
			return;
		}
		Fight f = new Fight();
		f.total = round(seconds);
		f.damage = damage;
		f.at = System.currentTimeMillis();
		// Auf die Kill-Zeit abgleichen: zu viel gezählt → anteilig kürzen, zu wenig → Rest als "Sonstiges"
		double factor = sum > seconds ? seconds / sum : 1;
		for (Phase p : Phase.values()) {
			Long ns = acc.get(p);
			if (ns == null) continue;
			double s = round(ns / 1e9 * factor);
			if (s >= 0.05) f.phases.put(p.name(), s);
		}
		if (sum < seconds && seconds - sum >= 0.05) f.phases.merge(Phase.OTHER.name(), round(seconds - sum), Double::sum);

		Stats s = stats.computeIfAbsent(cat, k -> new Stats());
		List<Fight> before = new ArrayList<>(s.recent);
		s.recent.add(f);
		while (s.recent.size() > RECENT) s.recent.removeFirst();
		save();
		if (debug()) HypixelSlayer.LOGGER.info("[Zeitanalyse] {} {} s: {} · Schaden {}", cat, f.total, f.phases, Math.round(f.damage));
		if (SlayerConfig.active(SlayerOptions.TA_CHAT)) chat(f, before);
	}

	private static void chat(Fight f, List<Fight> before) {
		MutableComponent msg = Component.literal(Lang.t("Zeitanalyse: ", "Time analysis: ")).withStyle(ChatFormatting.AQUA);
		List<String> parts = new ArrayList<>();
		if (SlayerConfig.active(SlayerOptions.TA_CHAT_PHASES)) {
			for (Phase p : Phase.values()) {
				if (p == Phase.IDLE || p == Phase.OTHER) continue;
				double v = f.get(p);
				if (v >= 0.1) parts.add(p.label() + " " + SlayerTracker.seconds(v));
			}
		}
		if (SlayerConfig.active(SlayerOptions.TA_CHAT_IDLE)) {
			parts.add(Phase.IDLE.label() + " " + SlayerTracker.seconds(f.get(Phase.IDLE)));
		}
		if (SlayerConfig.active(SlayerOptions.TA_CHAT_DPS) && f.dps() > 0) {
			parts.add(Format.fixedShort(f.dps()) + Lang.t("/s Schaden", "/s damage"));
		}
		msg.append(Component.literal(String.join(" · ", parts)).withStyle(ChatFormatting.WHITE));
		if (SlayerConfig.active(SlayerOptions.TA_CHAT_COMPARE)) {
			Fight top = averageOf(fastest(before, TOP));
			if (top != null && before.size() >= 3) {
				double diff = f.total - top.total;
				Phase worst = null;
				double worstDiff = 0.3;
				for (Phase p : Phase.values()) {
					double d = f.get(p) - top.get(p);
					if (d > worstDiff) {
						worstDiff = d;
						worst = p;
					}
				}
				String sign = diff >= 0 ? "+" : "−";
				String text = Lang.t("  (ggü. deinen schnellsten " + Math.min(TOP, before.size()) + ": ",
						"  (vs. your fastest " + Math.min(TOP, before.size()) + ": ") + sign + SlayerTracker.seconds(Math.abs(diff))
						+ (worst != null && diff > 0 ? Lang.t(", vor allem ", ", mostly ") + worst.label() + " +" + SlayerTracker.seconds(worstDiff) : "") + ")";
				msg.append(Component.literal(text).withStyle(diff > 0 ? ChatFormatting.GRAY : ChatFormatting.GREEN));
			}
		}
		if (parts.isEmpty() && !SlayerConfig.active(SlayerOptions.TA_CHAT_COMPARE)) return;
		SlayerTracker.chat(msg);
	}

	// ------------------------------------------------------------------ Auswertung

	public static Stats get(String cat) {
		return cat == null ? null : stats.get(cat);
	}

	/** Alle Kategorien eines Slayer-Typs mit Analysen, höchstes Tier zuerst. */
	public static List<Map.Entry<String, Stats>> forType(String type) {
		List<Map.Entry<String, Stats>> out = new ArrayList<>();
		for (Map.Entry<String, Stats> e : stats.entrySet()) {
			if (e.getKey().startsWith(type) && !e.getValue().recent.isEmpty()) out.add(e);
		}
		out.sort((a, b) -> Integer.compare(KillStats.tier(b.getKey()), KillStats.tier(a.getKey())));
		return out;
	}

	/** Die n schnellsten Kills. */
	public static List<Fight> fastest(List<Fight> fights, int n) {
		List<Fight> sorted = new ArrayList<>(fights);
		sorted.sort((a, b) -> Double.compare(a.total, b.total));
		return sorted.subList(0, Math.min(n, sorted.size()));
	}

	/** Durchschnitt mehrerer Kills als ein "Kampf" (null bei keinem). */
	public static Fight averageOf(List<Fight> fights) {
		if (fights.isEmpty()) return null;
		Fight avg = new Fight();
		for (Fight f : fights) {
			avg.total += f.total;
			avg.damage += f.damage;
			for (Map.Entry<String, Double> e : f.phases.entrySet()) avg.phases.merge(e.getKey(), e.getValue(), Double::sum);
		}
		int n = fights.size();
		avg.total /= n;
		avg.phases.replaceAll((k, v) -> v / n);
		// DPS über alle Kills: gesamter Schaden durch gesamte Schadenszeit (damage bleibt Summe / n für dps())
		avg.damage /= n;
		return avg;
	}

	public static void reset(String cat) {
		stats.remove(cat);
		save();
	}

	/** Für den CSV-Export: alle Kategorien. */
	public static Map<String, Stats> all() {
		return stats;
	}

	// ------------------------------------------------------------------ Speichern

	public static void load() {
		if (!Files.exists(FILE)) return;
		try (Reader reader = Files.newBufferedReader(FILE)) {
			Map<String, Stats> loaded = GSON.fromJson(reader, new TypeToken<LinkedHashMap<String, Stats>>() {}.getType());
			if (loaded == null) return;
			for (Stats s : loaded.values()) {
				if (s.recent == null) s.recent = new ArrayList<>();
				for (Fight f : s.recent) if (f.phases == null) f.phases = new LinkedHashMap<>();
			}
			stats = loaded;
		} catch (Exception e) {
			HypixelSlayer.LOGGER.warn("Konnte {} nicht lesen.", FILE, e);
		}
	}

	private static void save() {
		try {
			Files.createDirectories(FILE.getParent());
			try (Writer writer = Files.newBufferedWriter(FILE)) {
				GSON.toJson(stats, writer);
			}
		} catch (Exception e) {
			HypixelSlayer.LOGGER.warn("Konnte {} nicht speichern.", FILE, e);
		}
	}

	private static double round(double v) {
		return Math.round(v * 100) / 100.0;
	}

	private static boolean debug() {
		return SlayerConfig.get(SlayerOptions.DEBUG);
	}
}
