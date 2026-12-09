package io.github.virtualplaygroundv1.hypixelslayer.client.slayer;

import io.github.virtualplaygroundv1.hypixelslayer.HypixelSlayer;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerOptions;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SlayerQuestApi;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Glücks-Meter: zählt pro Slayer-Typ die Bosse (je Tier) und die seltenen Drops aus dem RNG-Meter-Menü und vergleicht
 * sie mit den erwarteten Drops (Chance aus dem Menü × Magic Find). Drops, die das RNG-Meter garantiert hat
 * (Chat-Meldung ohne Magic-Find-Angabe), zählen nicht als Glück, beenden aber die Pechsträhne.
 * Gespeichert in config/hypixelslayer_luck.json.
 */
public final class LuckStats {
	private LuckStats() {}

	private static final Pattern DROP = Pattern.compile(
			// Zwischen Zahl und "Magic Find" steht Hypixels Symbol aus der eigenen Schrift (z. B. U+E01A) oder ✯
			"^(?!.*:)(?:RARE|VERY RARE|CRAZY RARE|INSANE) DROP!\\s+\\(?(?:\\d+x )?(?<item>[^()]+?)\\)?(?:\\s+\\(\\+(?<mf>\\d+)%?[^)]*?Magic Find\\))?$");

	public static final class ItemLuck {
		/** Drops durch Glück (mit Magic-Find-Angabe). */
		public long drops = 0;
		/** Vom RNG-Meter garantierte Drops. */
		public long meterDrops = 0;
		/** Anzahl passender Bosse (ab Mindest-Tier) beim letzten Drop; -1 = noch kein Drop. */
		public long eligibleAtLastDrop = -1;
		public long lastDropAt = 0;
		/** Zuletzt bei diesem Item gesehenes Magic Find (Hypixel rechnet es je nach Item unterschiedlich), 0 = unbekannt. */
		public int magicFind = 0;
	}

	public static final class TypeLuck {
		/** Bosse pro Kategorie ("Revenant Horror V" → 812). */
		public Map<String, Long> bosses = new HashMap<>();
		public Map<String, ItemLuck> items = new HashMap<>();
		/** Zuletzt in einer Drop-Meldung gesehenes Magic Find, -1 = unbekannt. */
		public int magicFind = -1;
		public long since = System.currentTimeMillis();

		/** Bosse ab dem angegebenen Tier. */
		public long eligible(int minTier) {
			long n = 0;
			for (Map.Entry<String, Long> e : bosses.entrySet()) if (KillStats.tier(e.getKey()) >= minTier) n += e.getValue();
			return n;
		}

		public long totalBosses() {
			return eligible(0);
		}
	}

	/** Auswertung eines Items. */
	public record Result(String name, double chance, int minTier, long eligible, long drops, long meterDrops,
						 double expected, long sinceLast, double dryChance, double mfFactor) {
		/** Glück in Prozent (+67 = 67 % mehr Drops als erwartet), NaN ohne Erwartung. */
		public double luckPercent() {
			return expected > 0 ? (drops / expected - 1) * 100 : Double.NaN;
		}

		/** Durchschnittlich so viele Bosse pro Drop. */
		public double bossesPerDrop(double mfFactor) {
			return chance > 0 ? 100 / (chance * mfFactor) : -1;
		}
	}

	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("hypixelslayer_luck.json");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Map<String, TypeLuck> data = new LinkedHashMap<>();

	public static TypeLuck get(String type) {
		return data.get(type);
	}

	public static void onBossKilled(String category) {
		if (category == null || !SlayerConfig.get(SlayerOptions.LUCK_ENABLED)) return;
		TypeLuck t = data.computeIfAbsent(RngMeter.typeOf(category), k -> new TypeLuck());
		t.bosses.merge(category, 1L, Long::sum);
		save();
	}

	public static void onChat(String clean) {
		if (!SlayerConfig.get(SlayerOptions.LUCK_ENABLED)) return;
		Matcher m = DROP.matcher(clean.trim());
		if (!m.matches()) return;
		String category = SlayerQuestApi.latestCategory;
		if (category.isEmpty()) return;
		String type = RngMeter.typeOf(category);
		RngMeter.Meter meter = RngMeter.meter(type);
		String name = m.group("item").trim();
		// Nur Items aus dem RNG-Meter dieses Slayers (also echte Slayer-Drops mit bekannter Chance)
		if (meter == null || !meter.drops.containsKey(name)) return;
		RngMeter.DropInfo info = meter.drops.get(name);
		TypeLuck t = data.computeIfAbsent(type, k -> new TypeLuck());
		ItemLuck item = t.items.computeIfAbsent(name, k -> new ItemLuck());
		String mf = m.group("mf");
		if (mf != null) {
			item.drops++;
			t.magicFind = Integer.parseInt(mf);
			item.magicFind = t.magicFind;
		} else {
			item.meterDrops++;
		}
		item.eligibleAtLastDrop = t.eligible(info.minTier);
		item.lastDropAt = System.currentTimeMillis();
		SlayerQuestApi.debugPublic("Glücks-Meter: " + name + (mf != null ? " (Glück, " + mf + " MF)" : " (RNG-Meter)"));
		save();
	}

	public static double mfFactor(TypeLuck t) {
		return t != null && t.magicFind > 0 ? 1 + t.magicFind / 100.0 : 1;
	}

	/** Auswertung aller bekannten Items eines Slayer-Typs, seltenste zuerst. */
	public static List<Result> results(String type) {
		List<Result> out = new ArrayList<>();
		RngMeter.Meter meter = RngMeter.meter(type);
		if (meter == null) return out;
		TypeLuck t = data.get(type);
		for (Map.Entry<String, RngMeter.DropInfo> e : meter.drops.entrySet()) {
			RngMeter.DropInfo info = e.getValue();
			long eligible = t != null ? t.eligible(info.minTier) : 0;
			ItemLuck item = t != null ? t.items.get(e.getKey()) : null;
			// Magic Find dieses Items, sonst das zuletzt gesehene
			double mf = item != null && item.magicFind > 0 ? 1 + item.magicFind / 100.0 : mfFactor(t);
			long drops = item != null ? item.drops : 0;
			long meterDrops = item != null ? item.meterDrops : 0;
			long since = item != null && item.eligibleAtLastDrop >= 0 ? eligible - item.eligibleAtLastDrop : eligible;
			double p = Math.min(1, info.chance / 100 * mf);
			double expected = eligible * p;
			double dry = Math.pow(1 - p, since);
			out.add(new Result(e.getKey(), info.chance, info.minTier, eligible, drops, meterDrops, expected, since, dry, mf));
		}
		out.sort((a, b) -> Double.compare(a.chance(), b.chance()));
		return out;
	}

	public static void reset(String type) {
		data.remove(type);
		save();
	}

	public static void load() {
		if (!Files.exists(FILE)) return;
		try (Reader reader = Files.newBufferedReader(FILE)) {
			Map<String, TypeLuck> loaded = GSON.fromJson(reader, new TypeToken<LinkedHashMap<String, TypeLuck>>() {}.getType());
			if (loaded == null) return;
			for (TypeLuck t : loaded.values()) {
				if (t.bosses == null) t.bosses = new HashMap<>();
				if (t.items == null) t.items = new HashMap<>();
			}
			data = loaded;
		} catch (Exception e) {
			HypixelSlayer.LOGGER.warn("Konnte {} nicht lesen.", FILE, e);
		}
	}

	private static void save() {
		try {
			Files.createDirectories(FILE.getParent());
			try (Writer writer = Files.newBufferedWriter(FILE)) {
				GSON.toJson(data, writer);
			}
		} catch (Exception e) {
			HypixelSlayer.LOGGER.warn("Konnte {} nicht speichern.", FILE, e);
		}
	}
}
