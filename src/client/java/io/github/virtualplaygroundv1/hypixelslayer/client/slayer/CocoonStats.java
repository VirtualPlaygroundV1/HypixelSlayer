package io.github.virtualplaygroundv1.hypixelslayer.client.slayer;

import io.github.virtualplaygroundv1.hypixelslayer.HypixelSlayer;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SlayerProfitTracker;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Cocoon-Bilanz pro Kategorie ("Revenant Horror V"): Ein gecocoonter Boss (Primordial Belt) startet die nächste Quest
 * direkt mit dem Boss – ohne Spawn-Kosten (in den Logs bei allen 26 Cocoons keine Bank-Abbuchung) und ohne Mob-Phase.
 * Gespeichert in config/hypixelslayer_cocoons.json.
 */
public final class CocoonStats {
	private CocoonStats() {}

	public static final class Stats {
		public long bosses = 0;
		public long cocoons = 0;
		/** Gesparte Spawn-Kosten (zum Zeitpunkt des Cocoons bekannter genauer Preis). */
		public long savedCoins = 0;
		/** Mob-Phasen normaler Quests (Quest-Start bis Boss-Spawn) in Sekunden, für die gesparte Zeit. */
		public double mobPhaseSum = 0;
		public long mobPhaseCount = 0;
		/** Die letzten Mob-Phasen (für die Boss-ETA), älteste zuerst. */
		public java.util.List<Double> recentMobPhases = new java.util.ArrayList<>();
		/** Cocoons, deren Ersparnis noch nicht bewertet werden konnte (Spawn-Kosten noch unbekannt). */
		public long unpricedCocoons = 0;

		public double rate() {
			return bosses > 0 ? cocoons / (double) bosses : 0;
		}

		public double averageMobPhase() {
			return mobPhaseCount > 0 ? mobPhaseSum / mobPhaseCount : -1;
		}

		public double savedSeconds() {
			double avg = averageMobPhase();
			return avg > 0 ? avg * cocoons : -1;
		}
	}

	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("hypixelslayer_cocoons.json");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Map<String, Stats> stats = new LinkedHashMap<>();

	public static void onBossKilled(String category) {
		if (category == null) return;
		stats.computeIfAbsent(category, k -> new Stats()).bosses++;
		save();
	}

	/** @return die gesparten Spawn-Kosten dieses Cocoons (0 = unbekannt) */
	public static long onCocoon(String category) {
		if (category == null) return 0;
		Stats s = stats.computeIfAbsent(category, k -> new Stats());
		s.cocoons++;
		long cost = SlayerProfitTracker.exactCost(category);
		if (cost > 0) s.savedCoins += cost;
		else s.unpricedCocoons++;
		save();
		return cost;
	}

	public static void onMobPhase(String category, double seconds) {
		if (category == null || seconds <= 0 || seconds > 600) return;
		Stats s = stats.computeIfAbsent(category, k -> new Stats());
		s.mobPhaseSum += seconds;
		s.mobPhaseCount++;
		if (s.recentMobPhases == null) s.recentMobPhases = new java.util.ArrayList<>();
		s.recentMobPhases.add(Math.round(seconds * 100) / 100.0);
		while (s.recentMobPhases.size() > 10) s.recentMobPhases.removeFirst();
		save();
	}

	public static Stats get(String category) {
		return category == null ? null : stats.get(category);
	}

	/** Alle Kategorien eines Slayer-Typs, höchstes Tier zuerst. */
	public static List<Map.Entry<String, Stats>> forType(String type) {
		List<Map.Entry<String, Stats>> out = new ArrayList<>();
		for (Map.Entry<String, Stats> e : stats.entrySet()) {
			if (e.getKey().startsWith(type) && e.getValue().bosses > 0) out.add(e);
		}
		out.sort((a, b) -> Integer.compare(KillStats.tier(b.getKey()), KillStats.tier(a.getKey())));
		return out;
	}

	public static long totalCocoons(String type) {
		long n = 0;
		for (Map.Entry<String, Stats> e : forType(type)) n += e.getValue().cocoons;
		return n;
	}

	public static void reset(String category) {
		stats.remove(category);
		save();
	}

	public static void load() {
		if (!Files.exists(FILE)) return;
		try (Reader reader = Files.newBufferedReader(FILE)) {
			Map<String, Stats> loaded = GSON.fromJson(reader, new TypeToken<LinkedHashMap<String, Stats>>() {}.getType());
			if (loaded != null) stats = loaded;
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
}
