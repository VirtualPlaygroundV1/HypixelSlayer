/*
 * Aufbau der Anzeige portiert aus SkyHanni (SlayerProfitTracker.drawDisplay, SkyHanniItemTracker.drawItems/addTotalProfit,
 * SkyHanniTracker.buildFinalDisplay), https://github.com/hannibal2/SkyHanni – gezeichnet im Stil von Hypixel Slayer.
 * Original code: SkyHanni (https://github.com/SkyHanniStudios/SkyHanni), (c) the SkyHanni contributors, LGPL-2.1.
 * Translated from Kotlin to Java and modified for Hypixel Slayer (2026). This file is licensed under LGPL-2.1.
 */
package io.github.virtualplaygroundv1.hypixelslayer.client.profit;

import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerOptions;
import io.github.virtualplaygroundv1.hypixelslayer.client.gui.Ui;
import io.github.virtualplaygroundv1.hypixelslayer.client.hud.SlayerHud;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.BankGuard.Day;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SlayerProfitTracker.Data;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SlayerProfitTracker.DisplayMode;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SlayerProfitTracker.TrackedItem;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SlayerTracker;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Zeichnet den Slayer-Profit-Tracker und verarbeitet Klicks, Mausrad und Tooltips bei offenem Inventar. */
public final class ProfitTrackerDisplay {
	private ProfitTrackerDisplay() {}

	private static final int PAD = 5;
	private static final int LINE = 11;
	private static final int SEP = 5;
	/** SkyHanni "Items Shown": so viele Item-Zeilen auf einmal. */
	private static final int ITEMS_SHOWN = 10;
	private static final long RECENT_DROP = 10_000;

	private static final int GRAY = 0xFF9AA4B2;
	private static final int WHITE = 0xFFF0F3F6;
	private static final int DIM = 0xFF5F6875;
	private static final int GOLD = 0xFFFFB547;
	private static final int RED = 0xFFFF4D5E;
	private static final int GREEN = 0xFF4ADE80;
	private static final int YELLOW = 0xFFFFE08A;
	private static final int AQUA = 0xFF79C6DC;

	/** Uptime-Anzeige: 0 = aus, 1 = nur Session, 2 = nur Gesamt, 3 = beide. */
	private static boolean uptimeInView(DisplayMode mode) {
		return switch (SlayerConfig.choice(SlayerOptions.PROFIT_UPTIME)) {
			case 1 -> mode == DisplayMode.SESSION;
			case 2 -> mode == DisplayMode.TOTAL;
			case 3 -> true;
			default -> false;
		};
	}

	/** Klick-Aktion: button 0 = links, 1 = rechts. */
	interface Click {
		void run(int button, boolean ctrl, boolean shift);
	}

	/** Ein Textstück einer Zeile. */
	private record Cell(String text, int color, boolean strike) {
		static Cell of(String text, int color) {
			return new Cell(text, color, false);
		}
	}

	private static final class Line {
		final List<Cell> cells = new ArrayList<>();
		/** Tabellenzeile: Menge | Name | Preis. */
		Cell amount, name, price;
		Ui.TextStyle style = Ui.REGULAR;
		boolean separator;
		List<String> tooltip;
		Click click;
		/** Mausrad über dieser Zeile (z. B. Knöpfe zum Durchschalten). */
		java.util.function.IntConsumer scroll;
		boolean itemRow;

		boolean isTable() {
			return amount != null;
		}
	}

	private record Hit(int y, int h, Line line) {}

	private static int itemScroll = 0;
	private static int itemMaxScroll = 0;
	private static final List<Hit> hits = new ArrayList<>();
	private static int lastWidth = 0;

	// ------------------------------------------------------------------ Aufbau (drawDisplay)

	private static List<Line> build(Data data, String category, DisplayMode mode, boolean inventory) {
		List<Line> lines = new ArrayList<>();
		ItemPriceSource priceSource = SlayerProfitTracker.priceSource();

		Line title = new Line();
		title.style = Ui.SEMIBOLD;
		title.cells.add(Cell.of(category + " Profit-Tracker", SlayerHud.bossColor(category)));
		lines.add(title);
		lines.add(separator());

		// ---------- Items (drawItems)
		double profit = 0;
		boolean excludeHidden = SlayerConfig.get(SlayerOptions.PROFIT_EXCLUDE_HIDDEN);
		Map<String, Long> shown = new LinkedHashMap<>();
		for (Map.Entry<String, TrackedItem> e : data.items.entrySet()) {
			String id = e.getKey();
			TrackedItem item = e.getValue();
			double pricePer = SkyblockItems.COIN.equals(id) ? 1.0 : SkyblockItems.getPrice(id, priceSource);
			long price = (long) (pricePer * item.totalAmount);
			if (inventory || !item.hidden) shown.put(id, price);
			if (!item.hidden || !excludeHidden) profit += price;
		}
		List<Map.Entry<String, Long>> sorted = new ArrayList<>(shown.entrySet());
		sorted.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));

		int visible = Math.min(sorted.size(), ITEMS_SHOWN);
		itemMaxScroll = Math.max(0, sorted.size() - visible);
		itemScroll = Math.max(0, Math.min(itemMaxScroll, itemScroll));
		for (int i = itemScroll; i < itemScroll + visible; i++) {
			lines.add(itemRow(data, sorted.get(i).getKey(), sorted.get(i).getValue(), inventory));
		}
		if (!sorted.isEmpty()) lines.add(separator());

		// ---------- Spawn-Kosten und Bosse
		long spawnCost = data.slayerSpawnCost;
		Line cost = new Line();
		cost.cells.add(Cell.of(Lang.t("Spawn-Kosten: ", "Slayer Spawn Costs: "), GRAY));
		cost.cells.add(Cell.of(Format.fixedShort(spawnCost), RED));
		cost.tooltip = Lang.german()
				? List.of("§7Du hast insgesamt §c" + Format.fixedShort(spawnCost) + " §7bezahlt,", "§7um die Slayer-Quests zu starten.")
				: List.of("§7You paid §c" + Format.fixedShort(spawnCost) + " §7in total", "§7for starting the slayer quests.");
		lines.add(cost);
		profit += spawnCost;

		// ---------- Bank-Wächter: was Auto-Slayer heute von der Bank genommen hat
		if (BankGuard.enabled() && SlayerConfig.get(SlayerOptions.BANK_TRACKER_LINE)) {
			Day today = BankGuard.day(BankGuard.today());
			long todayCoins = today != null ? today.total() : 0;
			long dayLimit = BankGuard.dayLimit(), sessionLimit = BankGuard.sessionLimit();
			long session = BankGuard.sessionCoins();
			if (todayCoins > 0 || session > 0) {
				// Angezeigt wird das Limit, das näher am Erreichen ist
				double dayFrac = dayLimit > 0 ? todayCoins / (double) dayLimit : 0;
				double sesFrac = sessionLimit > 0 ? session / (double) sessionLimit : 0;
				boolean showSession = sesFrac > dayFrac;
				long used = showSession ? session : todayCoins;
				long limit = showSession ? sessionLimit : dayLimit;
				double frac = Math.max(dayFrac, sesFrac);
				Line bank = new Line();
				bank.cells.add(Cell.of(showSession ? Lang.t("Bank (Session): ", "Bank (session): ") : Lang.t("Bank (heute): ", "Bank (today): "), GRAY));
				bank.cells.add(Cell.of(Format.fixedShort(used) + (limit > 0 ? " / " + Format.fixedShort(limit) : ""),
						frac >= 1 ? RED : frac >= 0.8 ? GOLD : GREEN));
				bank.tooltip = List.of(Lang.t("§fBank-Wächter", "§fBank guard"), "",
						Lang.t("§7Diese Session: §e", "§7This session: §e") + Format.fixedShort(session)
								+ (sessionLimit > 0 ? " §7/ " + Format.fixedShort(sessionLimit) : "") + " §7(" + BankGuard.sessionQuests() + " Quests)",
						Lang.t("§7Heute: §e", "§7Today: §e") + Format.fixedShort(todayCoins) + (dayLimit > 0 ? " §7/ " + Format.fixedShort(dayLimit) : ""),
						Lang.t("§7Letzte 7 Tage: §e", "§7Last 7 days: §e") + Format.fixedShort(BankGuard.lastDays(7, null)),
						"", Lang.t("§7Nur Abbuchungen von Auto-Slayer von der Bank.", "§7Only auto-slayer withdrawals from the bank."));
				lines.add(bank);
			}
		}

		// ---------- Verbrauchte Items (Shuriken, Gummy Polar Bear): wie die Spawn-Kosten abziehen
		for (String id : List.of("FAKE_SHURIKEN", "REHEATED_GUMMY_POLAR_BEAR")) {
			long used = data.usedItems.getOrDefault(id, 0L);
			if (used <= 0) continue;
			String name = UsedItemTracker.ITEMS.get(id);
			double pricePer = SkyblockItems.getPrice(id, priceSource);
			long loss = (long) (pricePer * used);
			Line usedLine = new Line();
			usedLine.cells.add(Cell.of(name + " (" + Format.separators(used) + "x): ", GRAY));
			usedLine.cells.add(Cell.of("-" + Format.fixedShort(loss), RED));
			usedLine.tooltip = List.of("§f" + SkyblockItems.displayName(id), "",
					Lang.t("§7Verbraucht: §e", "§7Used: §e") + Format.separators(used),
					Lang.t("§7Preis pro Stück: §6", "§7Price each: §6") + Format.fixedShort(pricePer) + " §7(" + priceSource.sellName() + ")",
					Lang.t("§7Wird wie die Spawn-Kosten vom Profit abgezogen.", "§7Subtracted from the profit like the spawn costs."));
			lines.add(usedLine);
			profit -= loss;
		}

		String completed = Format.separators(data.slayerCompletedCount);
		Line bosses = new Line();
		bosses.cells.add(Cell.of(Lang.t("Bosse besiegt: ", "Bosses killed: "), GRAY));
		bosses.cells.add(Cell.of(completed, YELLOW));
		bosses.tooltip = Lang.german()
				? List.of("§7Du hast den " + category + "-Boss", "§e" + completed + " §7mal besiegt.")
				: List.of("§7You killed the " + category + " boss", "§e" + completed + " §7times.");
		lines.add(bosses);

		// ---------- Profit (addTotalProfit)
		long duration = data.getTotalUptime();
		addTotalProfit(lines, profit, data.slayerCompletedCount, duration, mode, category);

		// ---------- Preisquelle (nur im Inventar)
		if (inventory) {
			ItemPriceSource[] sources = ItemPriceSource.values();
			lines.add(button(Lang.t("Preisquelle", "Price Source"), priceSource.sellName(), priceSource.ordinal(), sources.length,
					i -> SlayerProfitTracker.setPriceSource(sources[i])));
		}

		// ---------- buildFinalDisplay: Uptime, Anzeige-Modus, Sitzungs-Knöpfe
		if (uptimeInView(mode)) {
			Line uptime = new Line();
			uptime.cells.add(Cell.of("Uptime: ", YELLOW));
			uptime.cells.add(Cell.of(Format.time(duration), AQUA));
			if (SlayerProfitTracker.isPaused()) uptime.cells.add(Cell.of(Lang.t(" (Pausiert!)", " (Paused!)"), RED));
			List<String> tips = new ArrayList<>();
			int afk = SlayerConfig.getInt(SlayerOptions.PROFIT_AFK_TIMEOUT);
			tips.add(Lang.t("§7Aktive Zeit: §b", "§7Active time: §b") + Format.time(duration));
			tips.add(Lang.t("§7Pausiert automatisch nach " + afk + " s ohne Änderung (AFK-Timer).",
					"§7Pauses automatically after " + afk + " s without changes (AFK timeout)."));
			uptime.tooltip = tips;
			lines.add(uptime);
		}
		if (inventory) {
			DisplayMode[] modes = DisplayMode.values();
			lines.add(button(Lang.t("Anzeige", "Display Mode"), mode.displayName(), mode.ordinal(), modes.length,
					i -> SlayerProfitTracker.setDisplayMode(modes[i])));
			if (mode == DisplayMode.SESSION) {
				Line reset = new Line();
				reset.cells.add(Cell.of(Lang.t("Session beenden!", "End session!"), RED));
				reset.tooltip = Lang.german()
						? List.of("§cBeendet die aktuelle Session", "§cdes " + category + " Profit-Trackers", "§cund speichert sie in der Profit-Historie.")
						: List.of("§cEnds the current session", "§cof the " + category + " Profit Tracker", "§cand saves it to the profit history.");
				reset.click = (b, c, s) -> {
					if (b == 0) SlayerProfitTracker.resetSession();
				};
				lines.add(reset);

				boolean paused = SlayerProfitTracker.isPaused();
				Line pause = new Line();
				pause.cells.add(Cell.of(paused ? Lang.t("Session fortsetzen!", "Resume session!") : Lang.t("Session pausieren!", "Pause session!"),
						paused ? GREEN : RED));
				String col = paused ? "§a" : "§c";
				pause.tooltip = Lang.german()
						? List.of(col + (paused ? "Setzt" : "Pausiert") + " die aktuelle Session", col + "des " + category + " Profit-Trackers" + (paused ? " fort." : "."))
						: List.of(col + "This will " + (paused ? "resume" : "pause") + " your", col + "current session of", col + category + " Profit Tracker");
				pause.click = (b, c, s) -> {
					if (b != 0) return;
					if (SlayerProfitTracker.isPaused()) SlayerProfitTracker.startSessionUptime();
					else SlayerProfitTracker.pauseSessionUptime();
				};
				lines.add(pause);
			}
		}
		return lines;
	}

	private static Line itemRow(Data data, String id, long price, boolean inventory) {
		TrackedItem item = data.items.get(id);
		boolean coin = SkyblockItems.COIN.equals(id);
		long displayAmount = coin ? item.timesGained : item.totalAmount;
		boolean hidden = item.hidden;
		boolean newDrop = System.currentTimeMillis() - item.lastTimeUpdated < RECENT_DROP && SlayerConfig.get(SlayerOptions.PROFIT_RECENT_DROPS);
		String name = coin ? Lang.t("Mob-Kill-Coins", "Mob Kill Coins") : SkyblockItems.displayName(id);

		Line line = new Line();
		line.itemRow = true;
		line.amount = Cell.of(Format.separators(displayAmount) + "x", newDrop ? GREEN : GRAY);
		line.name = new Cell(name, hidden ? DIM : (coin ? GOLD : SlayerOptions.textColor()), hidden);
		line.price = Cell.of(Format.fixedShort(price), hidden ? GRAY : (price < 0 ? RED : GOLD));

		// Tooltip (buildLore)
		List<String> lore = new ArrayList<>();
		lore.add("§f" + name);
		lore.add("");
		if (coin) {
			lore.add(Lang.t("§7Mobs töten gibt dir Coins (mehr mit Scavenger).", "§7Killing mobs gives you coins (more with Scavenger)."));
			lore.add(Lang.t("§7Du hast so §6" + Format.fixedShort(item.totalAmount) + " Coins §7bekommen.",
					"§7You got §6" + Format.fixedShort(item.totalAmount) + " coins §7that way."));
		} else {
			double rate = data.slayerCompletedCount > 0 ? Math.min(1.0, item.timesGained / (double) data.slayerCompletedCount) : 1.0;
			lore.add(Lang.t("§7Gedroppt: §e" + Format.separators(item.timesGained) + " §7mal.",
					"§7Dropped §e" + Format.separators(item.timesGained) + " §7times."));
			lore.add(Lang.t("§7Deine Droprate: §c", "§7Your drop rate: §c") + String.format(Format.locale(), "%.2f %%", rate * 100));
			// Verkaufs-Assistent: nur die Wege, die es für dieses Item gibt
			if (SlayerConfig.get(SlayerOptions.SELL_TOOLTIP)) {
				List<SellAssistant.Option> opts = SellAssistant.options(id, 1, false);
				if (!opts.isEmpty()) {
					lore.add("");
					lore.add(Lang.t("§6§lVerkaufen §r§7· pro Stück, nach Steuern", "§6§lSelling §r§7· each, after taxes"));
					for (int i = 0; i < opts.size(); i++) {
						SellAssistant.Option o = opts.get(i);
						lore.add((i == 0 ? "§a§l» " : "§l  ") + "§e§l" + o.place().displayName() + ": §6§l" + Format.fixedShort(o.net()) + " Coins");
					}
				}
			}
		}
		lore.add("");
		if (newDrop) {
			lore.add(Lang.t("§aDu hast dieses Item gerade erhalten.", "§aYou obtained this item recently."));
			lore.add("");
		}
		lore.add(Lang.t("§eKlicken zum " + (hidden ? "Einblenden" : "Ausblenden") + "!", "§eClick to " + (hidden ? "show" : "hide") + "!"));
		lore.add(Lang.t("§eStrg + Klick zum Entfernen!", "§eControl + Click to remove this item!"));
		line.tooltip = lore;
		line.click = (button, ctrl, shift) -> {
			if (button != 0) return;
			if (ctrl) SlayerProfitTracker.removeItem(id);
			else SlayerProfitTracker.toggleHidden(id, hidden);
		};
		return line;
	}

	/** Stand von Profit pro Stunde, eingefroren bis zum nächsten abgeschlossenen Boss. */
	private record HourSnapshot(String key, long completed, double perHour, double bossesPerHour, long duration) {}

	private static HourSnapshot hourSnapshot = null;

	/** Profit pro Stunde nur neu berechnen, wenn ein Boss fertig ist (oder Tracker, Ansicht bzw. Preisquelle wechseln). */
	private static HourSnapshot hourSnapshot(String key, double profit, long completed, long duration) {
		if (hourSnapshot == null || !hourSnapshot.key().equals(key) || hourSnapshot.completed() != completed) {
			double hours = duration / 3_600_000.0;
			hourSnapshot = new HourSnapshot(key, completed,
					duration > 0 ? profit / hours : 0, duration > 0 ? completed / hours : 0, duration);
		}
		return hourSnapshot;
	}

	private static void addTotalProfit(List<Line> lines, double profit, long totalAmount, long duration, DisplayMode mode, String category) {
		String prefix = profit < 0 ? "§c" : "§6";
		HourSnapshot snap = buildKey.startsWith("preview")
				? new HourSnapshot("", totalAmount, duration > 0 ? profit / (duration / 3_600_000.0) : 0,
						duration > 0 ? totalAmount / (duration / 3_600_000.0) : 0, duration)
				: hourSnapshot(category + "|" + mode + "|" + SlayerProfitTracker.priceSource(), profit, totalAmount, duration);
		String hourPrefix = snap.perHour() < 0 ? "§c" : "§6";
		List<String> stats = new ArrayList<>();
		if (totalAmount > 0) stats.add(Lang.t("§7Profit pro Boss: ", "§7Profit per boss: ") + prefix + Format.fixedShort(profit / totalAmount));
		if (snap.duration() > 0) stats.add(Lang.t("§7Profit pro Stunde: ", "§7Profit per hour: ") + hourPrefix + Format.fixedShort(snap.perHour()));
		if (totalAmount > 0 && snap.duration() > 0) {
			stats.add(Lang.t("§7Bosse pro Stunde: §e", "§7Bosses per hour: §e") + String.format(Format.locale(), "%.1f", snap.bossesPerHour()));
		}

		String profitLabel = mode.displayName() + Lang.t("-Profit: ", " Profit: ");
		String text = profitLabel + Format.separators(profit) + " " + Format.coins(profit);
		Line profitLine = new Line();
		profitLine.cells.add(Cell.of(profitLabel, YELLOW));
		profitLine.cells.add(Cell.of(Format.separators(profit) + " " + Format.coins(profit), profit < 0 ? RED : GOLD));
		List<String> tips = new ArrayList<>(stats);
		tips.add("");
		tips.add(Lang.t("§eKlicken zum Kopieren!", "§eClick to copy line!"));
		tips.add(Lang.t("§eShift + Klick: mit Statistik kopieren!", "§eShift Click to include stats in this tooltip!"));
		profitLine.tooltip = tips;
		profitLine.click = (b, c, shift) -> {
			if (b != 0) return;
			String line = category + " Profit-Tracker: " + text;
			StringBuilder full = new StringBuilder(line);
			for (int i = 0; i < Math.min(2, stats.size()); i++) full.append("\n ").append(stats.get(i).replaceAll("§.", ""));
			copy(shift ? full.toString() : line, "Profit");
		};
		lines.add(profitLine);

		// Profit pro Stunde: in denselben Ansichten wie die Uptime (Uptime aus: nur in der Session)
		boolean show = SlayerConfig.get(SlayerOptions.PROFIT_PER_HOUR)
				&& (SlayerConfig.choice(SlayerOptions.PROFIT_UPTIME) == 0 ? mode != DisplayMode.TOTAL : uptimeInView(mode));
		if (show && snap.duration() > 0) {
			double perHour = snap.perHour();
			String phLabel = Lang.t("Profit pro Stunde: ", "Profit Per Hour: ");
			String perHourText = phLabel + Format.fixedShort(perHour) + " Coins";
			Line ph = new Line();
			ph.cells.add(Cell.of(phLabel, YELLOW));
			ph.cells.add(Cell.of(Format.fixedShort(perHour) + " Coins", perHour < 0 ? RED : GOLD));
			ph.tooltip = List.of(
					Lang.t("§7Stand nach Boss §e", "§7As of boss §e") + Format.separators(snap.completed())
							+ Lang.t("§7, Uptime damals: §b", "§7, uptime then: §b") + Format.time(snap.duration()),
					Lang.t("§7Wird nach jedem Boss neu berechnet.", "§7Recalculated after every boss."), "",
					Lang.t("§eKlicken zum Kopieren!", "§eClick to copy line!"),
					Lang.t("§eShift + Klick: mit Statistik kopieren!", "§eShift Click to include stats in this tooltip!"));
			ph.click = (b, c, shift) -> {
				if (b != 0) return;
				String line = category + " Profit-Tracker: " + perHourText;
				copy(shift ? line + "\nUptime: " + Format.time(snap.duration()) : line, Lang.t("Profit pro Stunde", "profit per hour"));
			};
			lines.add(ph);
		}
	}

	/** Knopf zum Durchschalten (SkyHanni addButton): Linksklick vor, Rechtsklick zurück, Mausrad. */
	private static Line button(String label, String current, int index, int count, java.util.function.IntConsumer select) {
		Line line = new Line();
		line.cells.add(Cell.of(label + ": ", GRAY));
		line.cells.add(Cell.of("[" + current + "]", AQUA));
		line.tooltip = Lang.german()
				? List.of("§eKlicken zum Wechseln!", "§bRechtsklick: zurück", "§8Mausrad geht auch!")
				: List.of("§eClick to switch " + label + "!", "§bRight-click to go backwards!", "§8You can also mouse scroll!");
		line.click = (b, c, s) -> select.accept(Math.floorMod(index + (b == 1 ? -1 : 1), count));
		line.scroll = dir -> select.accept(Math.floorMod(index + (dir > 0 ? -1 : 1), count));
		return line;
	}

	private static Line separator() {
		Line l = new Line();
		l.separator = true;
		return l;
	}

	private static void copy(String text, String what) {
		Minecraft.getInstance().keyboardHandler.setClipboard(text);
		SlayerTracker.chat(Component.literal(Lang.t(SlayerProfitTracker.trackerName() + " " + what + " in die Zwischenablage kopiert!",
						"Copied " + SlayerProfitTracker.trackerName() + " " + what + " to clipboard!"))
				.withStyle(ChatFormatting.YELLOW));
	}

	// ------------------------------------------------------------------ Vorschau (Overlay-Editor)

	private static Data previewData() {
		Data d = new Data();
		d.slayerSpawnCost = -1_094_400;
		d.slayerCompletedCount = 12;
		d.uptimeMillis = 25 * 60_000;
		put(d, "REVENANT_FLESH", 1_534, 12);
		put(d, "FOUL_FLESH", 21, 7);
		put(d, "REVENANT_VISCERA", 4, 4);
		put(d, "ROTTEN_FLESH", 420, 12);
		put(d, SkyblockItems.COIN, 86_000, 230);
		d.usedItems.put("FAKE_SHURIKEN", 12L);
		d.usedItems.put("REHEATED_GUMMY_POLAR_BEAR", 1L);
		return d;
	}

	private static void put(Data d, String id, long amount, long times) {
		TrackedItem item = new TrackedItem();
		item.totalAmount = amount;
		item.timesGained = times;
		d.items.put(id, item);
	}

	// ------------------------------------------------------------------ Größe und Zeichnen

	/** Schlüssel der aktuell gebauten Anzeige (für eingefrorene Werte und die stabile Breite). */
	private static String buildKey = "";

	private static List<Line> currentLines(boolean preview, boolean inventory) {
		if (preview) {
			buildKey = "preview|" + inventory;
			return build(previewData(), "Revenant Horror V", DisplayMode.SESSION, inventory);
		}
		Data data = SlayerProfitTracker.displayed();
		if (data == null) return List.of();
		buildKey = SlayerProfitTracker.category() + "|" + SlayerProfitTracker.displayMode() + "|" + inventory;
		return build(data, SlayerProfitTracker.category(), SlayerProfitTracker.displayMode(), inventory);
	}

	/** Breite wächst nur mit, schrumpft aber nicht bei jeder kürzeren Zahl (sonst springt der Kasten). */
	private static final Map<String, Integer> stableWidths = new java.util.HashMap<>();

	/** Größe ohne Vergrößerung: {Breite, Höhe}; {0, 0} wenn nichts angezeigt wird. */
	public static int[] measure(Font font, boolean preview, boolean inventory) {
		return measure(font, currentLines(preview, inventory));
	}

	private static int[] columnWidths(Font font, List<Line> lines) {
		int a = 0, n = 0, p = 0;
		for (Line l : lines) {
			if (!l.isTable()) continue;
			a = Math.max(a, Ui.width(font, l.amount.text(), l.style));
			n = Math.max(n, Ui.width(font, l.name.text(), l.style));
			p = Math.max(p, Ui.width(font, l.price.text(), l.style));
		}
		return new int[] {a, n, p};
	}

	private static int[] measure(Font font, List<Line> lines) {
		if (lines.isEmpty()) return new int[] {0, 0};
		int[] cols = columnWidths(font, lines);
		int tableW = cols[0] > 0 ? cols[0] + 5 + cols[1] + 12 + cols[2] : 0;
		int w = tableW, h = 0;
		for (Line l : lines) {
			if (l.separator) {
				h += SEP;
				continue;
			}
			if (!l.isTable()) {
				int lw = 0;
				for (Cell c : l.cells) lw += Ui.width(font, c.text(), l.style);
				w = Math.max(w, lw);
			}
			h += LINE;
		}
		int width = Math.max(w + PAD * 2 + 4, stableWidths.getOrDefault(buildKey, 0));
		stableWidths.put(buildKey, width);
		return new int[] {width, h + PAD * 2 - 2};
	}

	/**
	 * Zeichnet bei (0, 0) in der aktuellen Pose.
	 * @param mx, my Mausposition in denselben (lokalen) Koordinaten, für Hover; NaN = keine Maus
	 * @return Tooltip der Zeile unter der Maus, oder null
	 */
	public static List<String> draw(GuiGraphicsExtractor g, Font font, boolean preview, boolean inventory, double mx, double my) {
		List<Line> lines = currentLines(preview, inventory);
		hits.clear();
		if (lines.isEmpty()) return null;
		int[] size = measure(font, lines);
		lastWidth = size[0];
		int[] cols = columnWidths(font, lines);
		boolean background = SlayerConfig.get(SlayerOptions.HUD_BACKGROUND);
		SlayerHud.drawPanel(g, size[0], size[1], background);

		List<String> tooltip = null;
		int contentW = size[0] - PAD * 2;
		int y = PAD;
		int firstItemY = -1, lastItemY = -1;
		for (Line l : lines) {
			if (l.separator) {
				g.fill(PAD, y + 1, PAD + contentW, y + 2, background ? 0xB03A4352 : 0x60FFFFFF);
				y += SEP;
				continue;
			}
			boolean hover = inventory && !Double.isNaN(mx) && mx >= 0 && mx < size[0] && my >= y - 1 && my < y + LINE - 1
					&& (l.click != null || l.tooltip != null || l.scroll != null);
			if (hover && (l.click != null || l.scroll != null)) Ui.fillRounded(g, 2, y - 2, size[0] - 4, LINE, 2, 0x30FFFFFF);
			if (hover) tooltip = l.tooltip;

			if (l.isTable()) {
				if (firstItemY < 0) firstItemY = y;
				lastItemY = y + LINE;
				int ax = PAD + cols[0] - Ui.width(font, l.amount.text(), l.style);
				text(g, font, l.amount, l.style, ax, y, background);
				text(g, font, l.name, l.style, PAD + cols[0] + 5, y, background);
				int px = PAD + contentW - Ui.width(font, l.price.text(), l.style) - 4;
				text(g, font, l.price, l.style, px, y, background);
			} else {
				int x = PAD;
				for (Cell c : l.cells) {
					text(g, font, c, l.style, x, y, background);
					x += Ui.width(font, c.text(), l.style);
				}
			}
			hits.add(new Hit(y - 1, LINE, l));
			y += LINE;
		}
		// Scrollbalken neben den Items, wenn nicht alle passen
		if (itemMaxScroll > 0 && firstItemY >= 0) {
			int trackH = lastItemY - firstItemY - 2;
			int total = itemMaxScroll + ITEMS_SHOWN;
			int barH = Math.max(6, trackH * ITEMS_SHOWN / total);
			int barY = firstItemY + (int) ((trackH - barH) * (itemScroll / (double) itemMaxScroll));
			g.fill(size[0] - 4, firstItemY, size[0] - 3, firstItemY + trackH, 0x40FFFFFF);
			g.fill(size[0] - 4, barY, size[0] - 3, barY + barH, 0xC079C6DC);
		}
		return tooltip;
	}

	private static void text(GuiGraphicsExtractor g, Font font, Cell c, Ui.TextStyle style, int x, int y, boolean background) {
		Ui.draw(g, font, c.text(), style, x, y, c.color(), !background);
		if (c.strike()) g.fill(x, y + 4, x + Ui.width(font, c.text(), style), y + 5, c.color());
	}

	// ------------------------------------------------------------------ Eingaben (lokale Koordinaten)

	private static Line lineAt(double mx, double my) {
		if (mx < 0 || mx >= lastWidth) return null;
		for (Hit h : hits) if (my >= h.y() && my < h.y() + h.h()) return h.line();
		return null;
	}

	/** @return true, wenn der Klick verbraucht wurde */
	public static boolean click(double mx, double my, int button, boolean ctrl, boolean shift) {
		Line l = lineAt(mx, my);
		if (l == null || l.click == null) return false;
		l.click.run(button, ctrl, shift);
		return true;
	}

	/** @return true, wenn das Mausrad verbraucht wurde */
	public static boolean scroll(double mx, double my, double amount) {
		Line l = lineAt(mx, my);
		if (l == null || amount == 0) return false;
		if (l.scroll != null) {
			l.scroll.accept(amount > 0 ? 1 : -1);
			return true;
		}
		if (l.itemRow && itemMaxScroll > 0) {
			itemScroll = Math.max(0, Math.min(itemMaxScroll, itemScroll + (amount > 0 ? -1 : 1)));
			return true;
		}
		return false;
	}
}
