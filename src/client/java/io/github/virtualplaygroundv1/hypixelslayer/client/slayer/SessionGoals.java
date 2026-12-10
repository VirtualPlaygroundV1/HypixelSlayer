package io.github.virtualplaygroundv1.hypixelslayer.client.slayer;

import io.github.virtualplaygroundv1.hypixelslayer.HypixelSlayer;
import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerOptions;
import io.github.virtualplaygroundv1.hypixelslayer.client.hud.AlertHud;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.Format;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SlayerProfitTracker;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Session-Ziele (Bosse, Profit, Slayer-Level). Eine Session beginnt mit jedem Spielstart oder mit "Ziele zurücksetzen".
 * Bosse und Profit werden hier selbst mitgezählt (dieselben Änderungen wie im Profit-Tracker, aber eigene Daten), damit
 * das Zurücksetzen oder Archivieren der Profit-Tracker-Session die Ziele nicht verändert.
 */
public final class SessionGoals {
	private SessionGoals() {}

	private static final String[] SLAYERS = {"Revenant Horror", "Tarantula Broodfather", "Sven Packmaster",
			"Voidgloom Seraph", "Inferno Demonlord", "Riftstalker Bloodfiend"};

	/** Daten dieser Session je Kategorie ("Revenant Horror V"). */
	private static final Map<String, SlayerProfitTracker.Data> data = new HashMap<>();
	/** Slayer-XP zu Beginn der Session je Slayer (für den Balken beim Ziel-Level). */
	private static final Map<String, Long> startXp = new HashMap<>();
	private static long startedAt = System.currentTimeMillis();

	private static boolean bossesDone, profitDone, levelDone, summaryDone;
	/** Gemerkte Ziel-Werte: ändert der Spieler ein Ziel, wird "erreicht" neu bestimmt. */
	private static String lastGoals = "";
	private static int ticks = 0;

	// ------------------------------------------------------------------ Mitzählen (vom Profit-Tracker)

	/** Dieselbe Änderung wie im Profit-Tracker auf die Session-Daten dieser Kategorie anwenden. */
	public static void track(String category, Consumer<SlayerProfitTracker.Data> fn) {
		if (category == null || category.isEmpty()) return;
		fn.accept(data.computeIfAbsent(category, k -> new SlayerProfitTracker.Data()));
	}

	public static void startUptime(String category) {
		if (category == null || category.isEmpty()) return;
		// Nur die aktuelle Kategorie läuft (nach einem Slayer-Wechsel die alte anhalten, sonst zählt die Zeit doppelt)
		for (Map.Entry<String, SlayerProfitTracker.Data> e : data.entrySet()) {
			if (!e.getKey().equals(category) && !e.getValue().stopwatch().isPaused()) e.getValue().stopwatch().pause();
		}
		data.computeIfAbsent(category, k -> new SlayerProfitTracker.Data()).stopwatch().start(true);
	}

	public static void pauseUptime(String category) {
		SlayerProfitTracker.Data d = category == null ? null : data.get(category);
		if (d != null) d.stopwatch().pause();
	}

	/** Knopf "Ziele zurücksetzen": neue Session für die Ziele. */
	public static void reset() {
		// Doppelklick nur einmal zählen
		if (System.currentTimeMillis() - startedAt < 2000) return;
		data.clear();
		startXp.clear();
		startedAt = System.currentTimeMillis();
		bossesDone = profitDone = levelDone = summaryDone = false;
		lastGoals = "";
		SlayerTracker.chat(Component.literal(Lang.t("Session-Ziele zurückgesetzt. Die Session beginnt jetzt neu.",
				"Session goals reset. The session starts over now.")).withStyle(ChatFormatting.YELLOW));
	}

	// ------------------------------------------------------------------ Werte

	private static boolean matches(String category) {
		int scope = SlayerConfig.choice(SlayerOptions.GOAL_SCOPE);
		if (scope <= 0) return true;
		if (!category.startsWith(SLAYERS[scope - 1])) return false;
		int tier = SlayerConfig.choice(SlayerOptions.GOAL_TIER);
		return tier <= 0 || category.endsWith(" " + SlayerLevels.roman(tier));
	}

	public static long bosses() {
		long n = 0;
		for (Map.Entry<String, SlayerProfitTracker.Data> e : data.entrySet()) {
			if (matches(e.getKey())) n += e.getValue().slayerCompletedCount;
		}
		return n;
	}

	public static double profit() {
		double p = 0;
		for (Map.Entry<String, SlayerProfitTracker.Data> e : data.entrySet()) {
			if (matches(e.getKey())) p += SlayerProfitTracker.profit(e.getValue(), SlayerProfitTracker.priceSource());
		}
		return p;
	}

	/** Aktive Spielzeit (ohne AFK) der gezählten Kategorien in ms. */
	private static long activeMs() {
		long ms = 0;
		for (Map.Entry<String, SlayerProfitTracker.Data> e : data.entrySet()) {
			if (matches(e.getKey())) ms += e.getValue().getTotalUptime();
		}
		return ms;
	}

	/** Aktive Zeit und Bosse eines Slayers (für die Restzeit beim Ziel-Level). */
	private static long[] slayerActive(String type) {
		long ms = 0, n = 0;
		for (Map.Entry<String, SlayerProfitTracker.Data> e : data.entrySet()) {
			if (!e.getKey().startsWith(type)) continue;
			ms += e.getValue().getTotalUptime();
			n += e.getValue().slayerCompletedCount;
		}
		return new long[] {ms, n};
	}

	/** Für das HUD: Name der Zählung, z. B. "Alle Slayer" oder "Revenant Horror V". */
	public static String scopeName() {
		int scope = SlayerConfig.choice(SlayerOptions.GOAL_SCOPE);
		if (scope <= 0) return Lang.t("Alle Slayer", "All slayers");
		int tier = SlayerConfig.choice(SlayerOptions.GOAL_TIER);
		return SLAYERS[scope - 1] + (tier > 0 ? " " + SlayerLevels.roman(tier) : "");
	}

	public static boolean anyGoal() {
		return SlayerConfig.get(SlayerOptions.GOALS) && (SlayerConfig.getInt(SlayerOptions.GOAL_BOSSES) > 0
				|| SlayerConfig.getInt(SlayerOptions.GOAL_PROFIT) > 0 || SlayerConfig.getInt(SlayerOptions.GOAL_LEVEL) > 0);
	}

	/** Eine Zeile im HUD: Bezeichnung, Wert, Anteil 0..1, erreicht? */
	public record Goal(String label, String value, double fraction, boolean done) {}

	public static List<Goal> goals() {
		List<Goal> out = new ArrayList<>();
		if (!anyGoal()) return out;
		long active = activeMs();

		int bossGoal = SlayerConfig.getInt(SlayerOptions.GOAL_BOSSES);
		if (bossGoal > 0) {
			long n = bosses();
			boolean done = n >= bossGoal;
			String eta = done ? "" : eta(active, n, bossGoal - n);
			out.add(new Goal(Lang.t("Bosse: ", "Bosses: "), n + " / " + bossGoal + percent(n, bossGoal) + eta, n / (double) bossGoal, done));
		}

		int profitGoal = SlayerConfig.getInt(SlayerOptions.GOAL_PROFIT);
		if (profitGoal > 0) {
			double p = profit(), goal = profitGoal * 1_000_000.0;
			boolean done = p >= goal;
			String eta = done || p <= 0 ? "" : eta(active, p, goal - p);
			out.add(new Goal("Profit: ", Format.fixedShort(p) + " / " + Format.fixedShort(goal) + percent(p, goal) + eta,
					Math.max(0, p / goal), done));
		}

		int levelGoal = SlayerConfig.getInt(SlayerOptions.GOAL_LEVEL);
		SlayerLevels.Slayer s = levelSlayer();
		if (levelGoal > 0 && s != null) {
			int target = Math.min(levelGoal, s.maxLevel());
			long cur = SlayerLevels.state(s.type()).totalXp(s);
			long need = s.xpFor(target);
			String label = short_(s.type()) + " LVL " + target + ": ";
			if (cur < 0) {
				out.add(new Goal(label, Lang.t("Level unbekannt – Maddox-Menü öffnen", "level unknown – open Maddox's menu"), 0, false));
			} else {
				long start = startXp.computeIfAbsent(s.type(), k -> cur);
				boolean done = cur >= need;
				String value = Format.fixedShort(cur) + " / " + Format.fixedShort(need) + " XP";
				if (!done) {
					String category = SlayerLevels.category(s, SlayerLevels.overviewTier(s));
					SlayerLevels.Plan plan = SlayerLevels.plan(s, category, need - cur);
					if (plan.bosses() > 0) {
						value += Lang.t(" · noch ~", " · ~") + plan.bosses() + Lang.t(" Bosse", " bosses left");
						long[] sa = slayerActive(s.type());
						double secPer = sa[1] > 0 ? sa[0] / 1000.0 / sa[1] : SlayerLevels.secondsPerBoss(category);
						if (secPer > 0) value += " (" + duration((long) (secPer * plan.bosses() * 1000)) + ")";
					}
				}
				double frac = need > start ? (cur - start) / (double) (need - start) : 1;
				out.add(new Goal(label, value, Math.max(0, Math.min(1, frac)), done));
			}
		}
		return out;
	}

	private static SlayerLevels.Slayer levelSlayer() {
		int i = SlayerConfig.choice(SlayerOptions.GOAL_LEVEL_SLAYER);
		return i >= 0 && i < SLAYERS.length ? SlayerLevels.byType(SLAYERS[i]) : null;
	}

	/** "Revenant Horror" → "Revenant". */
	private static String short_(String type) {
		int space = type.indexOf(' ');
		return space > 0 ? type.substring(0, space) : type;
	}

	private static String percent(double cur, double goal) {
		return " (" + (int) Math.floor(Math.max(0, Math.min(1, cur / goal)) * 100) + " %)";
	}

	/** Restzeit bei gleichem Tempo: " · ~1 h 20 min", leer wenn noch kein Tempo bekannt. */
	private static String eta(long activeMs, double done, double left) {
		if (activeMs < 60_000 || done <= 0) return "";
		return " · ~" + duration((long) (left / (done / activeMs)));
	}

	private static String duration(long ms) {
		long min = Math.max(1, Math.round(ms / 60_000.0));
		return min < 60 ? min + " min" : (min / 60) + " h " + (min % 60) + " min";
	}

	// ------------------------------------------------------------------ Meldungen

	public static void tick() {
		if (++ticks % 20 != 0 || Minecraft.getInstance().player == null || !anyGoal()) return;
		String goalsNow = SlayerConfig.getInt(SlayerOptions.GOAL_BOSSES) + "/" + SlayerConfig.getInt(SlayerOptions.GOAL_PROFIT) + "/"
				+ SlayerConfig.getInt(SlayerOptions.GOAL_LEVEL) + "/" + SlayerConfig.choice(SlayerOptions.GOAL_LEVEL_SLAYER) + "/"
				+ SlayerConfig.choice(SlayerOptions.GOAL_SCOPE) + "/" + SlayerConfig.choice(SlayerOptions.GOAL_TIER);
		boolean changed = !goalsNow.equals(lastGoals);
		lastGoals = goalsNow;

		List<Goal> goals = goals();
		int set = 0, reached = 0;
		for (Goal g : goals) {
			set++;
			if (g.done()) reached++;
		}
		int bossGoal = SlayerConfig.getInt(SlayerOptions.GOAL_BOSSES);
		int profitGoal = SlayerConfig.getInt(SlayerOptions.GOAL_PROFIT);
		int levelGoal = SlayerConfig.getInt(SlayerOptions.GOAL_LEVEL);
		boolean bossNow = bossGoal > 0 && bosses() >= bossGoal;
		boolean profitNow = profitGoal > 0 && profit() >= profitGoal * 1_000_000.0;
		boolean levelNow = false;
		SlayerLevels.Slayer s = levelSlayer();
		if (levelGoal > 0 && s != null) {
			long cur = SlayerLevels.state(s.type()).totalXp(s);
			levelNow = cur >= 0 && cur >= s.xpFor(Math.min(levelGoal, s.maxLevel()));
		}
		// Ziel geändert: schon erreichte Ziele nicht nachträglich melden
		if (changed) {
			bossesDone = bossNow;
			profitDone = profitNow;
			levelDone = levelNow;
			summaryDone = set > 0 && reached == set;
			return;
		}
		String time = Format.time(System.currentTimeMillis() - startedAt);
		if (bossNow && !bossesDone) {
			bossesDone = true;
			reachedAlert(bossGoal + Lang.t(" Bosse in ", " bosses in ") + time);
		}
		if (profitNow && !profitDone) {
			profitDone = true;
			reachedAlert(Format.fixedShort(profitGoal * 1_000_000.0) + Lang.t(" Profit in ", " profit in ") + time);
		}
		if (levelNow && !levelDone && s != null) {
			levelDone = true;
			reachedAlert(short_(s.type()) + " LVL " + Math.min(levelGoal, s.maxLevel()) + Lang.t(" erreicht", " reached"));
		}
		if (set > 0 && reached == set && !summaryDone) {
			summaryDone = true;
			if (SlayerConfig.get(SlayerOptions.GOAL_SUMMARY)) {
				SlayerTracker.chat(Component.literal(Lang.t("Session: ", "Session: ") + bosses() + Lang.t(" Bosse · ", " bosses · ")
						+ Format.fixedShort(profit()) + " Profit · " + time + Lang.t(" · alle Ziele erreicht!", " · all goals reached!"))
						.withStyle(ChatFormatting.GREEN));
			}
		}
	}

	private static void reachedAlert(String sub) {
		if (SlayerOptions.showPopup(SlayerOptions.TITLE_GOAL)) {
			AlertHud.showImportant(Lang.t("Ziel erreicht!", "Goal reached!"), sub,
					SlayerOptions.alertColor(SlayerOptions.TITLE_GOAL_COLOR, AlertHud.COLOR_KILL));
		}
		if (SlayerOptions.showChat(SlayerOptions.TITLE_GOAL)) {
			SlayerTracker.chat(Component.literal(Lang.t("Ziel erreicht: ", "Goal reached: ") + sub).withStyle(ChatFormatting.GREEN));
		}
		if (SlayerConfig.get(SlayerOptions.SOUND_GOAL)) {
			Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.5f));
		}
		if (SlayerConfig.get(SlayerOptions.DEBUG)) HypixelSlayer.LOGGER.info("[Ziele] Erreicht: {}", sub);
	}
}
