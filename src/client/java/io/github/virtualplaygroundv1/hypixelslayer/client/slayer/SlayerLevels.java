package io.github.virtualplaygroundv1.hypixelslayer.client.slayer;

import io.github.virtualplaygroundv1.hypixelslayer.HypixelSlayer;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerOptions;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.PurseApi;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SlayerProfitTracker;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SlayerQuestApi;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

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
 * Slayer-Level-Prognose: Level und restliche XP pro Slayer, gemessene XP pro Boss und die XP-Tabellen.
 * XP-Tabellen aus dem NEU-Repo (constants/leveling.json: slayer_xp, slayer_boss_xp, slayer_boss_xp_type, slayer_highest_tier).
 * Gespeichert in config/hypixelslayer_levels.json.
 */
public final class SlayerLevels {
	private SlayerLevels() {}

	/** Ein Slayer: Anzeigename, Name in der Chat-Meldung ("Zombie Slayer LVL 9"), XP-Tabelle und XP pro Boss je Tier. */
	public record Slayer(String type, String chatName, long[] totalXp, long[] bossXp) {
		public int maxLevel() {
			return totalXp.length;
		}

		public int maxTier() {
			return bossXp.length;
		}

		/** Gesamt-XP für ein Level (0 = Level 0). */
		public long xpFor(int level) {
			return level <= 0 ? 0 : totalXp[Math.min(level, totalXp.length) - 1];
		}
	}

	private static final long[] CLASSIC_5 = {5, 15, 200, 1000, 5000, 20000, 100000, 400000, 1000000};
	private static final long[] CLASSIC_10 = {10, 30, 250, 1500, 5000, 20000, 100000, 400000, 1000000};

	public static final List<Slayer> SLAYERS = List.of(
			new Slayer("Revenant Horror", "Zombie", CLASSIC_5, new long[] {5, 25, 100, 500, 1500}),
			new Slayer("Tarantula Broodfather", "Spider", CLASSIC_5, new long[] {5, 25, 100, 500, 1500}),
			new Slayer("Sven Packmaster", "Wolf", CLASSIC_10, new long[] {5, 25, 100, 500, 1500}),
			new Slayer("Voidgloom Seraph", "Enderman", CLASSIC_10, new long[] {5, 25, 100, 500}),
			new Slayer("Inferno Demonlord", "Blaze", CLASSIC_10, new long[] {5, 25, 100, 500}),
			new Slayer("Riftstalker Bloodfiend", "Vampire", new long[] {20, 75, 240, 840, 2400}, new long[] {10, 25, 60, 120, 150}));

	public static Slayer byType(String type) {
		for (Slayer s : SLAYERS) if (s.type().equals(type)) return s;
		return null;
	}

	private static Slayer byChatName(String name) {
		for (Slayer s : SLAYERS) if (s.chatName().equalsIgnoreCase(name)) return s;
		return null;
	}

	/** Gespeicherter Stand eines Slayers. */
	public static final class State {
		/** -1 = unbekannt. */
		public int level = -1;
		/** XP bis zum nächsten Level, -1 = unbekannt (oder Max-Level). */
		public long xpToNext = -1;
		/** Gemessene XP pro Boss je Kategorie ("Inferno Demonlord IV" → 625). */
		public Map<String, Long> xpPerBoss = new HashMap<>();
		/** Spawn-Kosten je Tier aus dem Maddox-Menü (1..5 → Coins bzw. Motes). */
		public Map<Integer, Long> menuCosts = new HashMap<>();
		/** Gesamt-XP bei der letzten Meldung (für die XP-pro-Boss-Messung), -1 = unbekannt. */
		public long lastTotal = -1;
		public String lastCategory = "";
		public long updatedAt = 0;

		public boolean maxed(Slayer s) {
			return level >= s.maxLevel();
		}

		/** Aktuelle Gesamt-XP, -1 = unbekannt. */
		public long totalXp(Slayer s) {
			if (level < 0) return -1;
			if (maxed(s)) return s.xpFor(s.maxLevel());
			if (xpToNext < 0) return s.xpFor(level);
			return s.xpFor(level + 1) - xpToNext;
		}
	}

	private static final Pattern LEVEL_CHAT = Pattern.compile(
			"^(?<name>[A-Za-z]+) Slayer LVL (?<level>\\d+) - (?:Next LVL in (?<next>[\\d,.]+[kKmM]?) XP!?|LVL MAXED OUT!?)");
	private static final Pattern MENU_LEVEL = Pattern.compile("^(?<name>[A-Za-z]+) Slayer: LVL (?<level>\\d+)");
	private static final Pattern MENU_COST = Pattern.compile("(?:Cost|Price)[^\\d]*(?<cost>[\\d,.]+[kKmM]?)\\s*(?:Coins|coins|Motes|motes)");
	private static final Pattern TIER_SUFFIX = Pattern.compile(" ([IVX]+)$");

	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("hypixelslayer_levels.json");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Map<String, State> states = new LinkedHashMap<>();
	private static int menuTicks = 0;
	private static Object dumped = null;

	public static State state(String type) {
		return states.computeIfAbsent(type, k -> new State());
	}

	// ------------------------------------------------------------------ Chat

	public static void onChat(String clean) {
		String line = clean.trim();
		if (!line.contains("Slayer LVL")) return;
		debug("Chat: " + line);
		Matcher m = LEVEL_CHAT.matcher(line);
		if (!m.find()) return;
		Slayer s = byChatName(m.group("name"));
		if (s == null) return;
		State st = state(s.type());
		st.level = Integer.parseInt(m.group("level"));
		String next = m.group("next");
		st.xpToNext = next != null ? Math.round(PurseApi.parse(next)) : -1;
		st.updatedAt = System.currentTimeMillis();

		// XP pro Boss messen: Unterschied der Gesamt-XP zwischen zwei Quests derselben Kategorie
		String category = SlayerQuestApi.latestCategory;
		long total = st.maxed(s) ? -1 : st.totalXp(s);
		if (total >= 0 && st.lastTotal >= 0 && category.equals(st.lastCategory) && !category.isEmpty()) {
			long diff = total - st.lastTotal;
			if (diff > 0 && diff < 10_000) {
				st.xpPerBoss.put(category, diff);
				debug("XP pro Boss (" + category + "): " + diff);
			}
		}
		st.lastTotal = total;
		st.lastCategory = category;
		save();
	}

	// ------------------------------------------------------------------ Maddox-Menüs

	public static void tick(Minecraft mc) {
		if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)) {
			menuTicks = 0;
			dumped = null;
			return;
		}
		if (menuTicks++ % 10 != 0 || menuTicks < 5) return;
		String title = io.github.virtualplaygroundv1.hypixelslayer.client.slayer.Sidebar.clean(screen.getTitle().getString());
		if (title.equals("Slayer")) {
			readSlayerMenu(mc, screen);
		} else if (byType(title) != null) {
			readBossMenu(mc, screen, byType(title));
		}
	}

	/** Maddox "Slayer": "☠ Revenant Horror" mit "Zombie Slayer: LVL 9". */
	private static void readSlayerMenu(Minecraft mc, AbstractContainerScreen<?> screen) {
		boolean changed = false;
		for (Slot slot : screen.getMenu().slots) {
			if (slot.container == mc.player.getInventory()) continue;
			for (String line : lore(slot.getItem())) {
				Matcher m = MENU_LEVEL.matcher(line);
				if (!m.find()) continue;
				Slayer s = byChatName(m.group("name"));
				if (s == null) continue;
				State st = state(s.type());
				int level = Integer.parseInt(m.group("level"));
				if (st.level != level) {
					// Neues Level aus dem Menü: die gespeicherten restlichen XP gehören zum alten Level
					st.xpToNext = -1;
					st.level = level;
					changed = true;
					debug(s.type() + ": LVL " + level + " (Menü)");
				}
			}
		}
		if (changed) save();
	}

	/** Boss-Menü ("Revenant Horror"): Tier-Items mit Kosten im Tooltip. */
	private static void readBossMenu(Minecraft mc, AbstractContainerScreen<?> screen, Slayer s) {
		State st = state(s.type());
		boolean changed = false;
		boolean debug = SlayerConfig.get(SlayerOptions.DEBUG) && dumped != screen;
		if (debug) {
			dumped = screen;
			debug("Boss-Menü '" + s.type() + "':");
		}
		for (Slot slot : screen.getMenu().slots) {
			if (slot.container == mc.player.getInventory()) continue;
			ItemStack stack = slot.getItem();
			if (stack.isEmpty()) continue;
			String name = io.github.virtualplaygroundv1.hypixelslayer.client.slayer.Sidebar.clean(stack.getHoverName().getString());
			List<String> lore = lore(stack);
			if (debug && !lore.isEmpty()) debug("  Slot " + slot.index + ": " + name + " | " + String.join(" | ", lore));
			// "Boss Leveling Rewards": "Current LVL: 7 | Blaze Slayer XP to LVL 8: | 138,100/400k" bzw. "Reached max level!"
			if (name.equals("Boss Leveling Rewards")) {
				if (readLevelItem(s, st, lore)) changed = true;
				continue;
			}
			Matcher t = TIER_SUFFIX.matcher(name);
			if (!t.find()) continue;
			int tier = KillStats.tier("x " + t.group(1));
			if (tier <= 0) continue;
			for (String line : lore) {
				Matcher c = MENU_COST.matcher(line);
				if (!c.find()) continue;
				try {
					long cost = Math.round(PurseApi.parse(c.group("cost")));
					if (cost > 0 && !Long.valueOf(cost).equals(st.menuCosts.get(tier))) {
						st.menuCosts.put(tier, cost);
						changed = true;
						debug(s.type() + " Tier " + tier + ": Kosten " + cost);
					}
				} catch (NumberFormatException ignored) {}
				break;
			}
		}
		if (changed) save();
	}

	private static final Pattern CURRENT_LEVEL = Pattern.compile("^Current LVL: (?<level>\\d+)");
	private static final Pattern XP_TO_LEVEL = Pattern.compile("XP to LVL (?<next>\\d+):?$");
	private static final Pattern XP_PROGRESS = Pattern.compile("^(?<have>[\\d,.]+[kKmM]?)\\s*/\\s*(?<need>[\\d,.]+[kKmM]?)$");

	/** Liest Level und genauen XP-Stand aus "Boss Leveling Rewards". @return true bei Änderung */
	private static boolean readLevelItem(Slayer s, State st, List<String> lore) {
		int level = -1;
		long have = -1, need = -1;
		for (int i = 0; i < lore.size(); i++) {
			Matcher c = CURRENT_LEVEL.matcher(lore.get(i));
			if (c.find()) level = Integer.parseInt(c.group("level"));
			if (XP_TO_LEVEL.matcher(lore.get(i)).find() && i + 1 < lore.size()) {
				Matcher p = XP_PROGRESS.matcher(lore.get(i + 1));
				if (p.find()) {
					try {
						have = Math.round(PurseApi.parse(p.group("have")));
						need = Math.round(PurseApi.parse(p.group("need")));
					} catch (NumberFormatException ignored) {}
				}
			}
		}
		if (level < 0) return false;
		long toNext = have >= 0 && need > have ? need - have : -1;
		if (st.level == level && st.xpToNext == toNext) return false;
		st.level = level;
		st.xpToNext = toNext;
		if (have >= 0) st.lastTotal = have;
		st.updatedAt = System.currentTimeMillis();
		debug(s.type() + ": LVL " + level + (toNext >= 0 ? ", " + have + " XP, noch " + toNext : "") + " (Boss-Menü)");
		return true;
	}

	private static List<String> lore(ItemStack stack) {
		List<String> out = new ArrayList<>();
		if (stack == null || stack.isEmpty()) return out;
		ItemLore lore = stack.get(DataComponents.LORE);
		if (lore == null) return out;
		for (Component c : lore.lines()) out.add(io.github.virtualplaygroundv1.hypixelslayer.client.slayer.Sidebar.clean(c.getString()));
		return out;
	}

	// ------------------------------------------------------------------ Rechnung

	/** Bosse, Kosten und Zeit für eine XP-Menge mit einer Kategorie. Werte &lt; 0 = unbekannt. */
	public record Plan(long bosses, long xpPerBoss, boolean measured, double cost, double seconds) {}

	public static String category(Slayer s, int tier) {
		return s.type() + " " + roman(tier);
	}

	/** XP pro Boss: gemessen (Level-Meldung oder RNG-Meter), sonst Grund-XP aus der Tabelle. */
	public static long xpPerBoss(Slayer s, String category, boolean[] measured) {
		State st = state(s.type());
		Long m = st.xpPerBoss.get(category);
		if (m == null) {
			RngMeter.Meter meter = RngMeter.meter(s.type());
			if (meter != null) m = meter.gainPerBoss.get(category);
		}
		if (m != null && m > 0) {
			if (measured != null) measured[0] = true;
			return m;
		}
		int tier = KillStats.tier(category);
		if (tier < 1 || tier > s.maxTier()) return -1;
		// Grund-XP: mit Aatrox (Slayer XP Buff) +25 %; gemessene Werte enthalten den Bonus schon
		long base = s.bossXp()[tier - 1];
		return MayorInfo.slayerXpBuff() ? Math.round(base * 1.25) : base;
	}

	/** Spawn-Kosten eines Tiers: gemessen (Profit-Tracker), sonst aus dem Maddox-Menü, sonst unbekannt (-1). */
	public static long spawnCost(Slayer s, int tier) {
		long exact = SlayerProfitTracker.exactCost(category(s, tier));
		if (exact > 0) return exact;
		Long menu = state(s.type()).menuCosts.get(tier);
		return menu != null ? menu : -1;
	}

	/** Sekunden pro Boss aus dem Profit-Tracker (Uptime ÷ Bosse), -1 = unbekannt. */
	public static double secondsPerBoss(String category) {
		SlayerProfitTracker.Data d = SlayerProfitTracker.totalFor(category);
		if (d == null || d.slayerCompletedCount <= 0 || d.getTotalUptime() <= 0) return -1;
		return d.getTotalUptime() / 1000.0 / d.slayerCompletedCount;
	}

	public static Plan plan(Slayer s, String category, long xp) {
		boolean[] measured = {false};
		long per = xpPerBoss(s, category, measured);
		if (per <= 0 || xp <= 0) return new Plan(xp <= 0 ? 0 : -1, per, measured[0], -1, -1);
		long bosses = (long) Math.ceil(xp / (double) per);
		int tier = KillStats.tier(category);
		long cost = spawnCost(s, tier);
		double sec = secondsPerBoss(category);
		return new Plan(bosses, per, measured[0], cost > 0 ? cost * (double) bosses : -1, sec > 0 ? sec * bosses : -1);
	}

	/**
	 * Tier für die Übersicht: das zuletzt gespielte Tier dieses Slayers, sonst das höchste mit Daten, sonst das höchste Tier.
	 */
	public static int overviewTier(Slayer s) {
		State st = state(s.type());
		if (st.lastCategory.startsWith(s.type()) && KillStats.tier(st.lastCategory) > 0) return KillStats.tier(st.lastCategory);
		String current = SlayerQuestApi.latestCategory;
		if (current.startsWith(s.type()) && KillStats.tier(current) > 0) return KillStats.tier(current);
		for (int t = s.maxTier(); t >= 1; t--) {
			if (SlayerProfitTracker.totalFor(category(s, t)) != null) return t;
		}
		return s.maxTier();
	}

	public static String roman(int n) {
		return switch (n) {
			case 1 -> "I";
			case 2 -> "II";
			case 3 -> "III";
			case 4 -> "IV";
			case 5 -> "V";
			default -> String.valueOf(n);
		};
	}

	// ------------------------------------------------------------------ Speichern

	public static void load() {
		if (!Files.exists(FILE)) return;
		try (Reader reader = Files.newBufferedReader(FILE)) {
			Map<String, State> loaded = GSON.fromJson(reader, new TypeToken<LinkedHashMap<String, State>>() {}.getType());
			if (loaded == null) return;
			for (State st : loaded.values()) {
				if (st.xpPerBoss == null) st.xpPerBoss = new HashMap<>();
				if (st.menuCosts == null) st.menuCosts = new HashMap<>();
				if (st.lastCategory == null) st.lastCategory = "";
			}
			states = loaded;
		} catch (Exception e) {
			HypixelSlayer.LOGGER.warn("Konnte {} nicht lesen.", FILE, e);
		}
	}

	private static void save() {
		try {
			Files.createDirectories(FILE.getParent());
			try (Writer writer = Files.newBufferedWriter(FILE)) {
				GSON.toJson(states, writer);
			}
		} catch (Exception e) {
			HypixelSlayer.LOGGER.warn("Konnte {} nicht speichern.", FILE, e);
		}
	}

	private static void debug(String message) {
		if (SlayerConfig.get(SlayerOptions.DEBUG)) HypixelSlayer.LOGGER.info("[Level] {}", message);
	}
}
