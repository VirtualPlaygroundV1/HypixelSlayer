package io.github.virtualplaygroundv1.hypixelslayer.client.slayer;

import io.github.virtualplaygroundv1.hypixelslayer.HypixelSlayer;
import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerOptions;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.Format;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.ItemPriceSource;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.PurseApi;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SkyblockItems;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SlayerProfitTracker;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SlayerQuestApi;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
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
 * RNG-Meter-Planer: merkt sich pro Slayer-Typ die gespeicherte RNG-XP, das gewählte Item und wie viel XP es braucht,
 * und rechnet aus, wie viele Bosse, wie viel Zeit und wie viele Coins es noch bis zum garantierten Drop sind.
 *
 * Quellen:
 * - Chat nach jedem Boss: "RNG Meter - 123,456 Stored XP" (Differenz = XP pro Boss)
 * - RNG-Meter-Menü bei Maddox ("Revenant Horror RNG Meter"): im Tooltip jedes Items "Slayer XP: 20,625/150,000",
 *   das gewählte Item trägt "SELECTED"
 */
public final class RngMeter {
	private RngMeter() {}

	private static final Pattern CHAT_XP = Pattern.compile("^RNG Meter - ([\\d,.]+[kKmM]?) Stored XP");
	private static final Pattern MENU_TITLE = Pattern.compile("^(.+) RNG Meter$");
	/** "Slayer XP: 5,725,940/250,000" (nicht gewählt) oder nur "5,725,940/25M" (gewähltes Item, Übersicht). */
	private static final Pattern LORE_XP = Pattern.compile("^(?:Slayer XP: )?([\\d,.]+[kKmMbB]?)\\s*/\\s*([\\d,.]+[kKmMbB]?)$");
	private static final Pattern TIER = Pattern.compile(" ([IVX]+)$");
	private static final Pattern CHAT_SET = Pattern.compile("^You set your (.+) RNG Meter to drop (.+)!$");
	private static final Pattern CHAT_RESET = Pattern.compile("^You reset your selected drop for your (.+) RNG Meter!$");
	/** Menü, dessen Inhalt schon ins Debug-Log geschrieben wurde (einmal pro Öffnen). */
	private static Object dumpedScreen = null;

	/** Gespeicherter Stand eines Slayer-Typs ("Revenant Horror"). */
	public static final class Meter {
		public long storedXp = -1;
		/** Gewähltes Item: Anzeigename, NEU-Name (für den Preis) und benötigte XP; goalNeeded -1 = keins gewählt. */
		public String goalName = "";
		public String goalId = "";
		public long goalNeeded = -1;
		/** Gemessene RNG-XP pro Boss je Kategorie ("Revenant Horror V" → 1875). */
		public Map<String, Long> gainPerBoss = new HashMap<>();
		/** Zuletzt gespielte Kategorie dieses Typs (für die Rechnung im Menü). */
		public String lastCategory = "";
		/** Im Menü gelesene benötigte XP aller Items (Name → XP), damit eine Auswahl per Chat sofort rechnen kann. */
		public Map<String, Long> knownNeeded = new HashMap<>();
		/** Drop-Chancen aus dem Menü (Name → Info), für das Glücks-Meter. */
		public Map<String, DropInfo> drops = new LinkedHashMap<>();

		public boolean hasGoal() {
			return !goalName.isEmpty();
		}
	}

	/** Ein Item aus dem RNG-Meter-Menü: "Minimum: Tier IV", "Odds: Pray RNGesus (0.2%)". */
	public static final class DropInfo {
		public String id = "";
		/** Grund-Chance pro Boss in Prozent (ohne Magic Find und Meter-Bonus). */
		public double chance = -1;
		public int minTier = 0;
	}

	private static final Pattern LORE_ODDS = Pattern.compile("^Odds: .*?\\((?<chance>[\\d.]+)%");
	private static final Pattern LORE_MIN_TIER = Pattern.compile("^Minimum: Tier (?<tier>[IVX]+)");

	public static Map<String, Meter> all() {
		return meters;
	}

	public static Meter meter(String type) {
		return meters.get(type);
	}

	/** Ergebnis der Rechnung für ein Item. Werte &lt; 0 = unbekannt. */
	public record Plan(long stored, long needed, long bosses, boolean gainEstimated, double seconds, double cost,
					   String category) {
		public double fraction() {
			return needed > 0 ? Math.min(1, Math.max(0, stored / (double) needed)) : 0;
		}
	}

	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("hypixelslayer_rng.json");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Map<String, Meter> meters = new LinkedHashMap<>();
	private static String lastCategory = "";
	private static int menuScanTicks = 0;

	// ------------------------------------------------------------------ Zugriff

	/** "Revenant Horror V" → "Revenant Horror". */
	public static String typeOf(String category) {
		int space = category.lastIndexOf(' ');
		return space > 0 && TIER.matcher(category).find() ? category.substring(0, space) : category;
	}

	/** Meter des aktuellen Slayers, oder null ohne laufende Quest. */
	public static Meter current() {
		String cat = SlayerQuestApi.latestCategory;
		if (cat.isEmpty()) return null;
		return meters.computeIfAbsent(typeOf(cat), k -> new Meter());
	}

	public static String currentCategory() {
		return SlayerQuestApi.latestCategory;
	}

	/** Rechnung für das gewählte Item des aktuellen Slayers. */
	public static Plan currentPlan() {
		Meter m = current();
		if (m == null || !m.hasGoal() || m.goalNeeded <= 0) return null;
		return plan(m, currentCategory(), m.storedXp, m.goalNeeded);
	}

	/**
	 * @param category Kategorie, mit der gerechnet wird ("Revenant Horror V")
	 * @param stored   aktuell gespeicherte XP (-1 = unbekannt, dann 0)
	 */
	public static Plan plan(Meter m, String category, long stored, long needed) {
		long have = Math.max(0, stored);
		long gain = m.gainPerBoss.getOrDefault(category, -1L);
		boolean estimated = false;
		if (gain <= 0) {
			gain = baseXp(category);
			estimated = true;
		}
		long bosses = -1;
		if (gain > 0) {
			// Wie bei SkyHanni: ist das Meter voll, kommt der Drop beim nächsten Boss
			bosses = Math.max(1, (long) Math.ceil((needed - have) / (double) gain) + 1);
			if (have >= needed) bosses = 1;
		}
		double seconds = -1, cost = -1;
		SlayerProfitTracker.Data d = SlayerProfitTracker.totalFor(category);
		if (bosses > 0 && d != null && d.slayerCompletedCount > 0) {
			long uptime = d.getTotalUptime();
			if (uptime > 0) seconds = uptime / 1000.0 / d.slayerCompletedCount * bosses;
		}
		if (bosses > 0) {
			long perBoss = SlayerProfitTracker.exactCost(category);
			if (perBoss <= 0 && d != null && d.slayerCompletedCount > 0) perBoss = -d.slayerSpawnCost / d.slayerCompletedCount;
			if (perBoss > 0) cost = perBoss * (double) bosses;
		}
		return new Plan(have, needed, bosses, estimated, seconds, cost, category);
	}

	/** Grund-Slayer-XP pro Boss ohne Boni, nur als Schätzung bis zum ersten gemessenen Kill. */
	private static long baseXp(String category) {
		Matcher t = TIER.matcher(category);
		if (!t.find()) return -1;
		int tier = switch (t.group(1)) {
			case "I" -> 1;
			case "II" -> 2;
			case "III" -> 3;
			case "IV" -> 4;
			case "V" -> 5;
			default -> 0;
		};
		if (tier == 0) return -1;
		boolean vampire = category.contains("Bloodfiend");
		// Das Meter füllt sich erst ab Tier III ("every time you defeat Revenant Horror III or higher")
		if (!vampire && tier < 3) return -1;
		long[] xp = vampire ? new long[] {10, 25, 60, 120, 150} : new long[] {5, 25, 100, 500, 1500};
		return xp[tier - 1];
	}

	/** Preis des Items (gleiche Preisquelle wie der Profit-Tracker), 0 = unbekannt. */
	public static double goalPrice(Meter m) {
		if (m.goalId == null || m.goalId.isEmpty()) return 0;
		return SkyblockItems.getPrice(m.goalId, SlayerProfitTracker.priceSource());
	}

	// ------------------------------------------------------------------ Chat

	public static void onChat(String clean) {
		if (!clean.contains("RNG Meter")) return;
		debug("Chat: " + clean);
		Matcher set = CHAT_SET.matcher(clean.trim());
		if (set.find()) {
			Meter m = meters.computeIfAbsent(set.group(1), k -> new Meter());
			String name = set.group(2);
			if (!name.equals(m.goalName)) {
				m.goalName = name;
				String id = SkyblockItems.fromItemName(name);
				m.goalId = id != null ? id : "";
				m.goalNeeded = m.knownNeeded.getOrDefault(name, m.knownNeeded.getOrDefault(m.goalId, -1L));
			}
			debug(set.group(1) + ": Ziel per Chat " + name + " (" + m.goalId + "), benötigt " + m.goalNeeded);
			save();
			return;
		}
		Matcher reset = CHAT_RESET.matcher(clean.trim());
		if (reset.find()) {
			Meter m = meters.computeIfAbsent(reset.group(1), k -> new Meter());
			m.goalName = "";
			m.goalId = "";
			m.goalNeeded = -1;
			debug(reset.group(1) + ": Ziel per Chat zurückgesetzt");
			save();
			return;
		}
		Matcher matcher = CHAT_XP.matcher(clean.trim());
		if (!matcher.find()) return;
		long xp;
		try {
			xp = Math.round(PurseApi.parse(matcher.group(1)));
		} catch (NumberFormatException e) {
			return;
		}
		String cat = !SlayerQuestApi.latestCategory.isEmpty() ? SlayerQuestApi.latestCategory : lastCategory;
		if (cat.isEmpty()) return;
		Meter m = meters.computeIfAbsent(typeOf(cat), k -> new Meter());
		long old = m.storedXp;
		m.storedXp = xp;
		m.lastCategory = cat;
		if (old >= 0) {
			long diff = xp - old;
			if (diff > 0) {
				m.gainPerBoss.put(cat, diff);
				debug("XP pro Boss (" + cat + "): " + diff);
			} else if (diff < 0 && m.hasGoal()) {
				// Das Item ist über das Meter gedroppt: Hypixel zieht die benötigte XP ab, der Rest bleibt gespeichert
				if (SlayerOptions.showChat(SlayerOptions.RNG_ALERT)) {
					SlayerTracker.chat(Component.literal(Lang.t("RNG-Meter: " + m.goalName + " erhalten! ",
									"RNG Meter: " + m.goalName + " obtained! "))
							.withStyle(ChatFormatting.LIGHT_PURPLE)
							.append(Component.literal(Lang.t("Verbraucht ", "Used ") + Format.separators(old - xp + gainOrZero(m, cat))
									+ " XP, " + Lang.t("übrig ", "left ") + Format.separators(xp) + " XP")
									.withStyle(ChatFormatting.GRAY)));
				}
				if (SlayerOptions.showPopup(SlayerOptions.RNG_ALERT)) {
					io.github.virtualplaygroundv1.hypixelslayer.client.hud.AlertHud.showImportant(
							Lang.t("RNG-Meter erhalten!", "RNG meter obtained!"), m.goalName,
							SlayerOptions.alertColor(SlayerOptions.RNG_ALERT_COLOR, io.github.virtualplaygroundv1.hypixelslayer.client.hud.AlertHud.COLOR_COCOON));
				}
			}
		}
		save();
	}

	private static long gainOrZero(Meter m, String category) {
		return Math.max(0, m.gainPerBoss.getOrDefault(category, 0L));
	}

	// ------------------------------------------------------------------ RNG-Meter-Menü

	public static void tick(Minecraft mc) {
		if (!SlayerQuestApi.latestCategory.isEmpty()) lastCategory = SlayerQuestApi.latestCategory;
		if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)) {
			menuScanTicks = 0;
			dumpedScreen = null;
			return;
		}
		// Debug: Titel jedes Menüs und bei RNG-/Slayer-Menüs alle Tooltips einmal ins Log (Items brauchen kurz zum Laden)
		if (SlayerConfig.get(SlayerOptions.DEBUG) && dumpedScreen != screen && menuScanTicks >= 10) {
			dumpedScreen = screen;
			dumpMenu(mc, screen);
		}
		// Die Items kommen kurz nach dem Öffnen; alle 10 Ticks neu lesen (Auswahl kann sich im Menü ändern)
		if (menuScanTicks++ % 10 != 0) return;
		if (Sidebar.clean(screen.getTitle().getString()).contains("Active Effects")) BuffTracker.onEffectsMenu(mc, screen);
		String type = menuType(screen);
		if (type != null) scanMenu(mc, screen, type);
		else if (Sidebar.clean(screen.getTitle().getString()).equals("Slayer")) scanSlayerMenu(mc, screen);
	}

	/**
	 * Maddox-Menü "Slayer": Das Item "Revenant Horror RNG Meter" zeigt Auswahl und Stand, z. B.
	 * "Selected Drop | Matcha Dye | Progress: 22.9% | 5,725,940/25M" oder "You don't have an RNG drop selected".
	 */
	private static void scanSlayerMenu(Minecraft mc, AbstractContainerScreen<?> screen) {
		for (Slot slot : screen.getMenu().slots) {
			if (slot.container == mc.player.getInventory()) continue;
			ItemStack stack = slot.getItem();
			Matcher t = MENU_TITLE.matcher(Sidebar.clean(stack.getHoverName().getString()));
			if (!t.find()) continue;
			readMeterItem(t.group(1), stack);
		}
	}

	/** Liest das Übersichts-Item eines RNG-Meters (Slayer-Menü oder oben im RNG-Meter-Menü). */
	private static void readMeterItem(String type, ItemStack stack) {
		List<String> lore = loreLines(stack);
		Meter m = meters.computeIfAbsent(type, k -> new Meter());
		boolean changed = false;
		for (int i = 0; i < lore.size(); i++) {
			String line = lore.get(i);
			if (line.startsWith("You don't have an RNG drop")) {
				if (m.hasGoal()) {
					m.goalName = "";
					m.goalId = "";
					m.goalNeeded = -1;
					changed = true;
					debug(type + ": kein Item gewählt (Menü)");
				}
			} else if (line.equals("Selected Drop") && i + 1 < lore.size()) {
				String name = lore.get(i + 1);
				if (!name.equals(m.goalName)) {
					m.goalName = name;
					String id = SkyblockItems.fromItemName(name);
					m.goalId = id != null ? id : "";
					changed = true;
				}
			} else if (line.startsWith("Stored Slayer XP:")) {
				long xp = parseNumber(line.substring("Stored Slayer XP:".length()));
				if (xp >= 0 && xp != m.storedXp) {
					m.storedXp = xp;
					changed = true;
				}
			} else {
				long[] xp = parseXpLine(line);
				if (xp != null && (xp[0] != m.storedXp || xp[1] != m.goalNeeded)) {
					m.storedXp = xp[0];
					m.goalNeeded = xp[1];
					changed = true;
				}
			}
		}
		if (changed) {
			debug(type + ": Menü-Stand " + m.goalName + " (" + m.goalId + ") " + m.storedXp + "/" + m.goalNeeded);
			save();
		}
	}

	private static long parseNumber(String s) {
		try {
			return Math.round(PurseApi.parse(s.trim()));
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	/** Slayer-Typ, wenn ein Slayer-RNG-Meter-Menü offen ist ("Revenant Horror RNG Meter"), sonst null. */
	public static String menuType(AbstractContainerScreen<?> screen) {
		Matcher t = MENU_TITLE.matcher(Sidebar.clean(screen.getTitle().getString()));
		if (!t.find()) return null;
		String type = t.group(1);
		if (type.equals("Catacombs") || type.contains("Crystal") || type.contains("Experimentation")) return null;
		return type;
	}

	private static void dumpMenu(Minecraft mc, AbstractContainerScreen<?> screen) {
		String title = Sidebar.clean(screen.getTitle().getString());
		debug("Menü geöffnet: '" + title + "'");
		if (!title.contains("RNG") && !title.contains("Slayer") && !title.contains("Effects")) return;
		for (Slot slot : screen.getMenu().slots) {
			if (slot.container == mc.player.getInventory()) continue;
			ItemStack stack = slot.getItem();
			if (stack.isEmpty()) continue;
			List<String> lore = loreLines(stack);
			if (lore.isEmpty()) continue;
			debug("  Slot " + slot.index + ": " + Sidebar.clean(stack.getHoverName().getString())
					+ " [" + SkyblockItems.internalName(stack) + "] | " + String.join(" | ", lore));
		}
	}

	/**
	 * RNG-Meter-Menü. Nicht gewählte Items: "Slayer XP: 5,725,940/250,000 | Click to select!",
	 * das gewählte Item: "Progress: 22.9% | 5,725,940/25M | … | SELECTED", oben (ohne Item-ID) das Übersichts-Item.
	 */
	private static void scanMenu(Minecraft mc, AbstractContainerScreen<?> screen, String type) {
		Meter m = meters.computeIfAbsent(type, k -> new Meter());
		boolean changed = false;
		for (Slot slot : screen.getMenu().slots) {
			if (slot.container == mc.player.getInventory()) continue;
			ItemStack stack = slot.getItem();
			String id = SkyblockItems.internalName(stack);
			if (id == null) {
				// Übersichts-Item "Revenant Horror RNG Meter"
				if (MENU_TITLE.matcher(Sidebar.clean(stack.getHoverName().getString())).find()) readMeterItem(type, stack);
				continue;
			}
			long[] xp = loreXp(stack);
			if (xp == null) continue;
			String name = Sidebar.clean(stack.getHoverName().getString()).replaceFirst("^◆ ", "");
			if (readDropInfo(m, name, id, stack)) changed = true;
			if (!Long.valueOf(xp[1]).equals(m.knownNeeded.get(id))) {
				m.knownNeeded.put(id, xp[1]);
				m.knownNeeded.put(name, xp[1]);
				changed = true;
			}
			if (loreContains(stack, "SELECTED")
					&& (!name.equals(m.goalName) || !id.equals(m.goalId) || m.goalNeeded != xp[1] || m.storedXp != xp[0])) {
				m.goalName = name;
				m.goalId = id;
				m.goalNeeded = xp[1];
				m.storedXp = xp[0];
				changed = true;
				debug(type + ": Ziel " + name + " (" + id + ") " + xp[0] + "/" + xp[1]);
			}
		}
		if (changed) save();
	}

	/** Chance und Mindest-Tier eines Items merken. @return true, wenn sich etwas geändert hat */
	private static boolean readDropInfo(Meter m, String name, String id, ItemStack stack) {
		double chance = -1;
		int minTier = 0;
		for (String line : loreLines(stack)) {
			Matcher o = LORE_ODDS.matcher(line);
			if (o.find()) {
				try {
					chance = Double.parseDouble(o.group("chance"));
				} catch (NumberFormatException ignored) {}
			}
			Matcher t = LORE_MIN_TIER.matcher(line);
			if (t.find()) minTier = KillStats.tier("x " + t.group("tier"));
		}
		if (chance <= 0) return false;
		DropInfo old = m.drops.get(name);
		if (old != null && old.chance == chance && old.minTier == minTier && old.id.equals(id)) return false;
		DropInfo info = new DropInfo();
		info.id = id;
		info.chance = chance;
		info.minTier = minTier;
		m.drops.put(name, info);
		debug("Drop-Chance " + name + ": " + chance + " % ab Tier " + minTier);
		return true;
	}

	/** {gespeichert, benötigt} aus "Slayer XP: a/b" bzw. beim gewählten Item aus der Zeile "a/b", oder null. */
	public static long[] loreXp(ItemStack stack) {
		for (String line : loreLines(stack)) {
			long[] xp = parseXpLine(line);
			if (xp != null) return xp;
		}
		return null;
	}

	public static long[] parseXpLine(String line) {
		Matcher x = LORE_XP.matcher(line);
		if (!x.find()) return null;
		try {
			return new long[] {Math.round(PurseApi.parse(x.group(1))), Math.round(PurseApi.parse(x.group(2)))};
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private static boolean loreContains(ItemStack stack, String text) {
		for (String line : loreLines(stack)) if (line.contains(text)) return true;
		return false;
	}

	public static List<String> loreLines(ItemStack stack) {
		List<String> out = new ArrayList<>();
		if (stack == null || stack.isEmpty()) return out;
		ItemLore lore = stack.get(DataComponents.LORE);
		if (lore == null) return out;
		for (Component c : lore.lines()) out.add(Sidebar.clean(c.getString()));
		return out;
	}

	// ------------------------------------------------------------------ Planer im Tooltip

	/** Hängt im RNG-Meter-Menü an jedes Item Bosse, Zeit und Kosten bis zum Drop an. */
	public static void appendTooltip(ItemStack stack, List<Component> lines) {
		if (!SlayerConfig.get(SlayerOptions.RNG_TOOLTIP)) return;
		Minecraft mc = Minecraft.getInstance();
		if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)) return;
		String type = menuType(screen);
		if (type == null) return;
		long[] xp = loreXp(stack);
		if (xp == null) return;

		Meter m = meters.computeIfAbsent(type, k -> new Meter());
		String category = !m.lastCategory.isEmpty() ? m.lastCategory : bestCategory(m);
		lines.add(Component.empty());
		lines.add(Component.literal(Lang.t("RNG-Planer", "RNG Planner"))
				.withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD)
				.append(Component.literal(category.isEmpty() ? "" : "  (" + category + ")")
						.withStyle(s -> s.withBold(false).withColor(ChatFormatting.DARK_GRAY))));
		if (category.isEmpty()) {
			lines.add(Component.literal(Lang.t("Töte einen Boss dieses Slayers, dann wird gerechnet.",
					"Kill a boss of this slayer to get an estimate.")).withStyle(ChatFormatting.GRAY));
			return;
		}
		Plan p = plan(m, category, xp[0], xp[1]);
		for (String[] row : rows(p, 0)) {
			// Gelb und fett wie der Verkaufs-Tooltip
			lines.add(Component.literal(row[0]).withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD)
					.append(Component.literal(row[1]).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)));
		}
	}

	/** Kategorie mit gemessener XP (höchstes Tier), falls noch keine zuletzt gespielte bekannt ist. */
	private static String bestCategory(Meter m) {
		String best = "";
		for (String c : m.gainPerBoss.keySet()) if (c.compareTo(best) > 0) best = c;
		return best;
	}

	/** Zeilen {Beschriftung, Wert} für HUD und Tooltip. */
	public static List<String[]> rows(Plan p, double price) {
		List<String[]> rows = new ArrayList<>();
		if (p.bosses() < 0) {
			rows.add(new String[] {Lang.t("Bosse: ", "Bosses: "), Lang.t("unbekannt", "unknown")});
			return rows;
		}
		String bosses = p.bosses() == 1 ? Lang.t("nächster Boss!", "next boss!")
				: (p.gainEstimated() ? "≈ " : "") + Format.separators(p.bosses());
		rows.add(new String[] {Lang.t("Noch: ", "Left: "), p.bosses() == 1 ? bosses : bosses + Lang.t(" Bosse", " bosses")});
		rows.add(new String[] {Lang.t("Zeit: ", "Time: "), p.seconds() >= 0 ? "≈ " + hoursMinutes(p.seconds()) : "–"});
		rows.add(new String[] {Lang.t("Spawn-Kosten: ", "Spawn cost: "), p.cost() >= 0 ? Format.fixedShort(p.cost()) : "–"});
		if (price > 0) rows.add(new String[] {Lang.t("Wert: ", "Value: "), Format.fixedShort(price)});
		return rows;
	}

	/** Dauer nur in Stunden und Minuten, auf ganze Minuten aufgerundet: "93h 12m", "45m" (mindestens "1m"). */
	public static String hoursMinutes(double seconds) {
		long minutes = Math.max(1, (long) Math.ceil(seconds / 60.0 - 1e-9));
		long h = minutes / 60, m = minutes % 60;
		return h > 0 ? h + "h " + m + "m" : m + "m";
	}

	// ------------------------------------------------------------------ Speichern

	public static void load() {
		if (!Files.exists(FILE)) return;
		try (Reader reader = Files.newBufferedReader(FILE)) {
			Map<String, Meter> loaded = GSON.fromJson(reader, new TypeToken<LinkedHashMap<String, Meter>>() {}.getType());
			if (loaded == null) return;
			for (Meter m : loaded.values()) {
				if (m.gainPerBoss == null) m.gainPerBoss = new HashMap<>();
				if (m.goalName == null) m.goalName = "";
				if (m.goalId == null) m.goalId = "";
				if (m.lastCategory == null) m.lastCategory = "";
				if (m.knownNeeded == null) m.knownNeeded = new HashMap<>();
				if (m.drops == null) m.drops = new LinkedHashMap<>();
			}
			meters = loaded;
		} catch (Exception e) {
			HypixelSlayer.LOGGER.warn("Konnte {} nicht lesen.", FILE, e);
		}
	}

	private static void save() {
		try {
			Files.createDirectories(FILE.getParent());
			try (Writer writer = Files.newBufferedWriter(FILE)) {
				GSON.toJson(meters, writer);
			}
		} catch (Exception e) {
			HypixelSlayer.LOGGER.warn("Konnte {} nicht speichern.", FILE, e);
		}
	}

	private static void debug(String message) {
		if (SlayerConfig.get(SlayerOptions.DEBUG)) HypixelSlayer.LOGGER.info("[RNG] {}", message);
	}
}
