package io.github.virtualplaygroundv1.hypixelslayer.client.slayer;

import io.github.virtualplaygroundv1.hypixelslayer.HypixelSlayer;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Kill-Zeit-Statistik pro Kategorie ("Revenant Horror V"): Bestzeit, Durchschnitt, Median und die letzten 50 Kills.
 * Gespeichert in config/hypixelslayer_kills.json.
 */
public final class KillStats {
	private KillStats() {}

	public static final int RECENT = 50;
	private static final Pattern TIER = Pattern.compile(" ([IVX]+)$");

	public static final class Stats {
		/** Letzte Kill-Zeiten in Sekunden, älteste zuerst. */
		public List<Double> recent = new ArrayList<>();
		public double best = -1;
		/** Zeitpunkt der Bestzeit (System.currentTimeMillis). */
		public long bestAt = 0;
		public long count = 0;
		public double sum = 0;

		public double average() {
			return count > 0 ? sum / count : -1;
		}

		public double recentAverage() {
			if (recent.isEmpty()) return -1;
			double s = 0;
			for (double d : recent) s += d;
			return s / recent.size();
		}

		public double recentMedian() {
			if (recent.isEmpty()) return -1;
			List<Double> sorted = new ArrayList<>(recent);
			sorted.sort(Double::compare);
			int n = sorted.size();
			return n % 2 == 1 ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2;
		}
	}

	/** Ergebnis eines Kills: neue Bestzeit? previousBest -1 = erster Kill dieser Kategorie. */
	public record Result(boolean personalBest, double previousBest, Stats stats) {}

	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("hypixelslayer_kills.json");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Map<String, Stats> stats = new LinkedHashMap<>();

	public static Result record(String category, double seconds) {
		Stats s = stats.computeIfAbsent(category, k -> new Stats());
		double previous = s.best;
		boolean pb = previous > 0 && seconds < previous;
		if (previous <= 0 || seconds < previous) {
			s.best = seconds;
			s.bestAt = System.currentTimeMillis();
		}
		s.count++;
		s.sum += seconds;
		s.recent.add(Math.round(seconds * 100) / 100.0);
		while (s.recent.size() > RECENT) s.recent.removeFirst();
		save();
		return new Result(pb, previous, s);
	}

	public static Stats get(String category) {
		return category == null ? null : stats.get(category);
	}

	/** Alle Kategorien eines Slayer-Typs ("Revenant Horror"), höchstes Tier zuerst. */
	public static List<Map.Entry<String, Stats>> forType(String type) {
		List<Map.Entry<String, Stats>> out = new ArrayList<>();
		for (Map.Entry<String, Stats> e : stats.entrySet()) {
			if (e.getKey().startsWith(type) && e.getValue().count > 0) out.add(e);
		}
		out.sort((a, b) -> Integer.compare(tier(b.getKey()), tier(a.getKey())));
		return out;
	}

	public static long totalKills(String type) {
		long n = 0;
		for (Map.Entry<String, Stats> e : forType(type)) n += e.getValue().count;
		return n;
	}

	public static void reset(String category) {
		stats.remove(category);
		save();
	}

	public static int tier(String category) {
		Matcher m = TIER.matcher(category);
		if (!m.find()) return 0;
		return switch (m.group(1)) {
			case "I" -> 1;
			case "II" -> 2;
			case "III" -> 3;
			case "IV" -> 4;
			case "V" -> 5;
			default -> 0;
		};
	}

	public static void load() {
		if (!Files.exists(FILE)) return;
		try (Reader reader = Files.newBufferedReader(FILE)) {
			Map<String, Stats> loaded = GSON.fromJson(reader, new TypeToken<LinkedHashMap<String, Stats>>() {}.getType());
			if (loaded == null) return;
			for (Stats s : loaded.values()) if (s.recent == null) s.recent = new ArrayList<>();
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
}
