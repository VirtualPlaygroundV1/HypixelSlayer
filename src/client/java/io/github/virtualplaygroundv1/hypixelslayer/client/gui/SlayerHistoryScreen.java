package io.github.virtualplaygroundv1.hypixelslayer.client.gui;

import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;
import io.github.virtualplaygroundv1.hypixelslayer.client.hud.SlayerHud;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.Format;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.ItemPriceSource;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SkyblockItems;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SlayerProfitTracker;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SlayerProfitTracker.Data;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SlayerProfitTracker.HistorySession;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SlayerProfitTracker.TrackedItem;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.UsedItemTracker;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Profit-Historie: pro Slayer die letzten 10 abgeschlossenen Sessions. */
public class SlayerHistoryScreen extends Screen {
	private static final int TOP_BAR = 26;
	private static final int SIDEBAR = 112;

	private static final int GREEN = 0xFF4ADE80;
	private static final int RED = 0xFFFF4D5E;
	private static final int GOLD = 0xFFFFB547;

	record SlayerEntry(String type, String shortName, Item icon) {}

	static final List<SlayerEntry> SLAYERS = List.of(
			new SlayerEntry("Revenant Horror", "Revenant", Items.ROTTEN_FLESH),
			new SlayerEntry("Tarantula Broodfather", "Tarantula", Items.STRING),
			new SlayerEntry("Sven Packmaster", "Sven", Items.BONE),
			new SlayerEntry("Voidgloom Seraph", "Voidgloom", Items.ENDER_PEARL),
			new SlayerEntry("Inferno Demonlord", "Inferno", Items.BLAZE_ROD),
			new SlayerEntry("Riftstalker Bloodfiend", "Vampire", Items.REDSTONE));

	private final Screen parent;
	private final List<Ui.Hotspot> hotspots = new ArrayList<>();
	private SlayerEntry selected;
	/** Aufgeklappte Sessions (Typ + Nummer). */
	private final Set<String> expanded = new HashSet<>();
	private double scroll = 0;
	private int maxScroll = 0;

	public SlayerHistoryScreen(Screen parent) {
		super(Component.literal("Hypixel Slayer"));
		this.parent = parent;
		// Mit dem aktuell gespielten Slayer starten
		String current = SlayerProfitTracker.category();
		selected = SLAYERS.getFirst();
		for (SlayerEntry e : SLAYERS) if (!current.isEmpty() && current.startsWith(e.type())) selected = e;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float partialTick) {
		super.extractRenderState(g, mx, my, partialTick);
		hotspots.clear();

		int pw = Math.min(width - 20, 500);
		int ph = Math.min(height - 16, 310);
		int px = (width - pw) / 2;
		int py = (height - ph) / 2;
		Ui.box(g, px, py, pw, ph, 6, Ui.PANEL, Ui.PANEL_BORDER);

		// ---------- Obere Leiste
		boolean backHover = Ui.inside(mx, my, px + 6, py + 5, 16, 16);
		Ui.draw(g, font, "<", Ui.SEMIBOLD, px + 11, py + 9, backHover ? Ui.TEXT : Ui.TEXT_MUTED);
		addHotspot(g, px + 6, py + 5, 16, 16, mx, my, this::onClose);
		String title = Lang.t("Profit-Historie", "Profit History");
		Ui.draw(g, font, title, Ui.SEMIBOLD, px + 28, py + 9, Ui.CYAN);
		String hint = Lang.t("Letzte ", "Last ") + SlayerProfitTracker.MAX_HISTORY + Lang.t(" Sessions pro Slayer · Preise: ", " sessions per slayer · Prices: ")
				+ SlayerProfitTracker.priceSource().sellName();
		// Knöpfe: Tracker-Einstellungen und CSV-Export
		int bx = SlayerPageScreen.drawTopButton(g, font, hotspots, Lang.t("Einstellungen", "Settings"), px + pw - 28, py, mx, my,
				() -> minecraft.gui.setScreen(new SlayerSettingsScreen(this, "Profit")));
		bx = SlayerPageScreen.drawTopButton(g, font, hotspots, Lang.t("Als CSV exportieren", "Export as CSV"), bx - 5, py, mx, my,
				io.github.virtualplaygroundv1.hypixelslayer.client.export.CsvExport::exportAll);
		int hintX = px + 28 + Ui.width(font, title, Ui.SEMIBOLD) + 10;
		Ui.drawClipped(g, font, hint, Ui.SMALL, hintX, py + 10, Ui.TEXT_DIM, bx - 8 - hintX);

		boolean closeHover = Ui.inside(mx, my, px + pw - 20, py + 5, 14, 16);
		Ui.draw(g, font, "x", Ui.SEMIBOLD, px + pw - 16, py + 9, closeHover ? Ui.TEXT : Ui.TEXT_MUTED);
		addHotspot(g, px + pw - 20, py + 5, 14, 16, mx, my, () -> minecraft.gui.setScreen(null));
		g.fill(px + 1, py + TOP_BAR, px + pw - 1, py + TOP_BAR + 1, Ui.PANEL_BORDER);

		// ---------- Seitenleiste: Slayer
		g.fill(px + 1, py + TOP_BAR + 1, px + SIDEBAR, py + ph - 3, Ui.SIDEBAR);
		g.fill(px + SIDEBAR, py + TOP_BAR + 1, px + SIDEBAR + 1, py + ph - 1, Ui.PANEL_BORDER);
		int sy = py + TOP_BAR + 6;
		for (SlayerEntry e : SLAYERS) {
			boolean sel = e == selected;
			boolean hover = Ui.inside(mx, my, px + 5, sy, SIDEBAR - 10, 22);
			if (sel) Ui.box(g, px + 5, sy, SIDEBAR - 10, 22, 3, 0xFF16243A, Ui.TILE_ACTIVE_BORDER);
			else if (hover) Ui.fillRounded(g, px + 5, sy, SIDEBAR - 10, 22, 3, 0xFF161B23);
			g.item(new ItemStack(e.icon()), px + 9, sy + 3);
			Ui.draw(g, font, e.shortName(), Ui.REGULAR, px + 29, sy + 4, sel || hover ? Ui.TEXT : Ui.TEXT_MUTED);
			int count = SlayerProfitTracker.history(e.type()).size();
			Ui.draw(g, font, count + (count == 1 ? " Session" : " Sessions"), Ui.SMALL, px + 29, sy + 13, Ui.TEXT_DIM);
			final SlayerEntry entry = e;
			addHotspot(g, px + 5, sy, SIDEBAR - 10, 22, mx, my, () -> {
				selected = entry;
				scroll = 0;
			});
			sy += 25;
		}

		// ---------- Inhalt: Sessions
		int cx = px + SIDEBAR + 10;
		int cw = pw - SIDEBAR - 22;
		int top = py + TOP_BAR + 1;
		int bottom = py + ph - 2;
		g.enableScissor(px + SIDEBAR + 1, top, px + pw - 1, bottom);
		int y = top + 8 - (int) scroll;
		Ui.draw(g, font, selected.type(), Ui.HEADING, cx, y + 3, SlayerHud.bossColor(selected.type()));
		y += 24;

		List<HistorySession> sessions = SlayerProfitTracker.history(selected.type());
		if (sessions.isEmpty()) {
			Ui.draw(g, font, Lang.t("Noch keine Sessions.", "No sessions yet."), Ui.REGULAR, cx + 2, y, Ui.TEXT_MUTED);
			Ui.draw(g, font, Lang.t("Eine Session wird gespeichert, wenn du sie im Tracker beendest",
					"A session is saved when you end it in the tracker"), Ui.SMALL, cx + 2, y + 13, Ui.TEXT_DIM);
			Ui.draw(g, font, Lang.t("oder den Server verlässt.", "or leave the server."), Ui.SMALL, cx + 2, y + 23, Ui.TEXT_DIM);
			y += 36;
		}
		for (HistorySession s : sessions) {
			y = sessionCard(g, s, cx, y, cw, top, bottom, mx, my) + 6;
		}
		g.disableScissor();

		int contentHeight = (y + (int) scroll) - top;
		maxScroll = Math.max(0, contentHeight - (bottom - top));
		if (scroll > maxScroll) scroll = maxScroll;
		if (maxScroll > 0) {
			int trackH = bottom - top - 8;
			int barH = Math.max(20, trackH * (bottom - top) / contentHeight);
			int barY = top + 4 + (int) ((trackH - barH) * (scroll / maxScroll));
			Ui.fillRounded(g, px + pw - 6, barY, 3, barH, 1, 0xFF3A4250);
		}
	}

	/** Zeichnet eine Session-Karte. @return y unter der Karte */
	private int sessionCard(GuiGraphicsExtractor g, HistorySession s, int x, int y, int w, int top, int bottom, int mx, int my) {
		Data d = s.data;
		ItemPriceSource src = SlayerProfitTracker.priceSource();
		String key = s.type + "#" + s.number;
		boolean open = expanded.contains(key);

		// Drops nach Wert sortiert
		List<Map.Entry<String, TrackedItem>> items = new ArrayList<>(d.items.entrySet());
		items.sort((a, b) -> Double.compare(
				SlayerProfitTracker.itemValue(b.getKey(), b.getValue().totalAmount, src),
				SlayerProfitTracker.itemValue(a.getKey(), a.getValue().totalAmount, src)));

		int h = 61;
		if (open) h += 14 + (items.size() + d.usedItems.size() + 1) * 10;

		boolean visible = y + h > top && y < bottom;
		boolean hover = visible && Ui.inside(mx, my, x, Math.max(y, top), w, h) && my >= top && my < bottom;
		Ui.box(g, x, y, w, h, 5, hover ? Ui.TILE_HOVER : Ui.TILE, hover ? Ui.TILE_BORDER_HOVER : Ui.TILE_BORDER);

		// Zeile 1: Nummer, Zeitraum, Tier
		String title = "Session " + s.number;
		Ui.draw(g, font, title, Ui.SEMIBOLD, x + 8, y + 7, Ui.TEXT);
		Ui.draw(g, font, period(s), Ui.SMALL, x + 14 + Ui.width(font, title, Ui.SEMIBOLD), y + 8, Ui.TEXT_MUTED);
		String tier = s.category != null && s.category.contains(" ") ? "Tier " + s.category.substring(s.category.lastIndexOf(' ') + 1) : "";
		if (!tier.isEmpty()) {
			int tw = Ui.width(font, tier, Ui.SMALL) + 10;
			Ui.box(g, x + w - tw - 8, y + 6, tw, 12, 4, 0xFF1C222C, 0xFF3A4352);
			Ui.draw(g, font, tier, Ui.SMALL, x + w - tw - 3, y + 9, Ui.TEXT_MUTED);
		}

		// Zeile 2: Kennzahlen
		String stats = Format.separators(d.slayerCompletedCount) + Lang.t(" Bosse · Uptime ", " bosses · uptime ") + Format.time(d.getTotalUptime())
				+ Lang.t(" · Spawn-Kosten ", " · spawn costs ") + Format.fixedShort(d.slayerSpawnCost);
		Ui.drawClipped(g, font, stats, Ui.SMALL, x + 8, y + 21, Ui.TEXT_MUTED, w - 16);

		// Zeile 3: Profit und Profit pro Stunde
		double profit = SlayerProfitTracker.profit(d, src);
		String profitText = (profit >= 0 ? "+" : "") + Format.separators(profit) + " Coins";
		Ui.draw(g, font, "Profit: ", Ui.REGULAR, x + 8, y + 32, Ui.TEXT_MUTED);
		Ui.draw(g, font, profitText, Ui.SEMIBOLD, x + 8 + Ui.width(font, "Profit: ", Ui.REGULAR), y + 32, profit >= 0 ? GREEN : RED);
		long uptime = d.getTotalUptime();
		String perHour = uptime > 0 ? Format.fixedShort(profit / (uptime / 3_600_000.0)) + "/h" : "–/h";
		Ui.draw(g, font, perHour, Ui.SEMIBOLD, x + w - 8 - Ui.width(font, perHour, Ui.SEMIBOLD), y + 32, GOLD);

		// Zeile 4: wertvollste Drops (zugeklappt) bzw. alle Drops (aufgeklappt)
		if (!open) {
			StringBuilder top3 = new StringBuilder();
			for (int i = 0; i < Math.min(3, items.size()); i++) {
				if (i > 0) top3.append("  ·  ");
				top3.append(Format.separators(items.get(i).getValue().totalAmount)).append("x ").append(itemName(items.get(i).getKey()));
			}
			String line = items.isEmpty() ? Lang.t("Keine Drops", "No drops")
					: top3 + (items.size() > 3 ? "  ·  +" + (items.size() - 3) + Lang.t(" weitere", " more") : "");
			Ui.drawClipped(g, font, line, Ui.SMALL, x + 8, y + 45, Ui.TEXT_DIM, w - 16);
		} else {
			int ly = y + 47;
			g.fill(x + 8, ly - 3, x + w - 8, ly - 2, Ui.PANEL_BORDER);
			ly += 4;
			for (Map.Entry<String, TrackedItem> e : items) {
				row(g, x, w, ly, Format.separators(e.getValue().totalAmount) + "x", itemName(e.getKey()),
						Format.fixedShort(SlayerProfitTracker.itemValue(e.getKey(), e.getValue().totalAmount, src)), GOLD);
				ly += 10;
			}
			row(g, x, w, ly, "", Lang.t("Spawn-Kosten", "Spawn costs"), Format.fixedShort(d.slayerSpawnCost), RED);
			ly += 10;
			for (Map.Entry<String, Long> e : d.usedItems.entrySet()) {
				String name = UsedItemTracker.ITEMS.getOrDefault(e.getKey(), SkyblockItems.displayName(e.getKey()));
				row(g, x, w, ly, Format.separators(e.getValue()) + "x", name,
						"-" + Format.fixedShort(SlayerProfitTracker.itemValue(e.getKey(), e.getValue(), src)), RED);
				ly += 10;
			}
		}

		if (hover) {
			hotspots.add(new Ui.Hotspot(x, Math.max(y, top), w, Math.min(h, bottom - Math.max(y, top)), () -> {
				if (!expanded.remove(key)) expanded.add(key);
			}));
			g.requestCursor(CursorTypes.POINTING_HAND);
		}
		return y + h;
	}

	private void row(GuiGraphicsExtractor g, int x, int w, int y, String amount, String name, String value, int valueColor) {
		Ui.draw(g, font, amount, Ui.SMALL, x + 44 - Ui.width(font, amount, Ui.SMALL), y, Ui.TEXT_MUTED);
		Ui.drawClipped(g, font, name, Ui.SMALL, x + 50, y, Ui.TEXT, w - 120);
		Ui.draw(g, font, value, Ui.SMALL, x + w - 10 - Ui.width(font, value, Ui.SMALL), y, valueColor);
	}

	private static String itemName(String id) {
		return SkyblockItems.COIN.equals(id) ? Lang.t("Mob-Kill-Coins", "Mob Kill Coins") : SkyblockItems.displayName(id);
	}

	/** z. B. "Heute, 20:14 – 20:51" bzw. "02.12.2026, 20:14 – 20:51". */
	private static String period(HistorySession s) {
		ZoneId zone = ZoneId.systemDefault();
		ZonedDateTime start = Instant.ofEpochMilli(s.start).atZone(zone);
		ZonedDateTime end = Instant.ofEpochMilli(s.end).atZone(zone);
		DateTimeFormatter date = DateTimeFormatter.ofPattern(Lang.german() ? "dd.MM.yyyy" : "MM/dd/yyyy");
		DateTimeFormatter time = DateTimeFormatter.ofPattern(Lang.german() ? "HH:mm" : "h:mm a", java.util.Locale.US);
		String day = start.toLocalDate().equals(LocalDate.now(zone)) ? Lang.t("Heute", "Today") : start.format(date);
		String text = day + ", " + start.format(time) + " – ";
		if (!start.toLocalDate().equals(end.toLocalDate())) text += end.format(date) + ", ";
		return text + end.format(time);
	}

	private void addHotspot(GuiGraphicsExtractor g, int x, int y, int w, int h, int mx, int my, Runnable action) {
		hotspots.add(new Ui.Hotspot(x, y, w, h, action));
		if (Ui.inside(mx, my, x, y, w, h)) g.requestCursor(CursorTypes.POINTING_HAND);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) {
			for (Ui.Hotspot h : List.copyOf(hotspots)) {
				if (h.contains(event.x(), event.y())) {
					h.action().run();
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
		scroll = Math.max(0, Math.min(maxScroll, scroll - scrollY * 18));
		return true;
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
