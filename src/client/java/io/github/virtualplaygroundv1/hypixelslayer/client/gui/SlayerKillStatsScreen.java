package io.github.virtualplaygroundv1.hypixelslayer.client.gui;

import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;
import io.github.virtualplaygroundv1.hypixelslayer.client.gui.SlayerHistoryScreen.SlayerEntry;
import io.github.virtualplaygroundv1.hypixelslayer.client.hud.SlayerHud;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.Format;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SlayerProfitTracker;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.KillStats;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.KillStats.Stats;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SlayerTracker;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.TimeAnalysis;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Kill-Zeit-Statistik (/slayer kills): pro Slayer und Tier Bestzeit, Durchschnitt, Median und die letzten 50 Kills. */
public class SlayerKillStatsScreen extends Screen {
	private static final int TOP_BAR = 26;
	private static final int SIDEBAR = 112;
	private static final int CHART_H = 56;

	private static final int GREEN = 0xFF4ADE80;
	private static final int GOLD = 0xFFFFB547;
	private static final int BAR = 0xFF3D6FB8;
	private static final int BAR_HOVER = 0xFF79C6DC;

	private final Screen parent;
	private final List<Ui.Hotspot> hotspots = new ArrayList<>();
	private SlayerEntry selected;
	private double scroll = 0;
	private int maxScroll = 0;
	/** Kategorie, deren "Zurücksetzen" einmal geklickt wurde, und bis wann die Bestätigung gilt. */
	private String confirmReset = null;
	private long confirmUntil = 0;
	/** Reiter "Zeitanalyse" statt "Kill-Zeiten". */
	private boolean analysis = false;

	public SlayerKillStatsScreen(Screen parent) {
		super(Component.literal("Hypixel Slayer"));
		this.parent = parent;
		String current = SlayerProfitTracker.category();
		selected = SlayerHistoryScreen.SLAYERS.getFirst();
		for (SlayerEntry e : SlayerHistoryScreen.SLAYERS) if (!current.isEmpty() && current.startsWith(e.type())) selected = e;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float partialTick) {
		super.extractRenderState(g, mx, my, partialTick);
		hotspots.clear();
		if (confirmReset != null && System.currentTimeMillis() > confirmUntil) confirmReset = null;

		int pw = Math.min(width - 20, 500);
		int ph = Math.min(height - 16, 310);
		int px = (width - pw) / 2;
		int py = (height - ph) / 2;
		Ui.box(g, px, py, pw, ph, 6, Ui.PANEL, Ui.PANEL_BORDER);

		// ---------- Obere Leiste
		boolean backHover = Ui.inside(mx, my, px + 6, py + 5, 16, 16);
		Ui.draw(g, font, "<", Ui.SEMIBOLD, px + 11, py + 9, backHover ? Ui.TEXT : Ui.TEXT_MUTED);
		addHotspot(g, px + 6, py + 5, 16, 16, mx, my, this::onClose);
		String title = Lang.t("Kill-Zeiten", "Kill Times");
		Ui.draw(g, font, title, Ui.SEMIBOLD, px + 28, py + 9, Ui.CYAN);
		String hint = Lang.t("Bestzeit, Durchschnitt und die letzten " + KillStats.RECENT + " Kills",
				"Personal best, average and the last " + KillStats.RECENT + " kills");
		int bx = SlayerPageScreen.drawTopButton(g, font, hotspots, Lang.t("Einstellungen", "Settings"), px + pw - 28, py, mx, my,
				() -> minecraft.gui.setScreen(new SlayerSettingsScreen(this, "Statistik")));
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
		for (SlayerEntry e : SlayerHistoryScreen.SLAYERS) {
			boolean sel = e == selected;
			boolean hover = Ui.inside(mx, my, px + 5, sy, SIDEBAR - 10, 22);
			if (sel) Ui.box(g, px + 5, sy, SIDEBAR - 10, 22, 3, 0xFF16243A, Ui.TILE_ACTIVE_BORDER);
			else if (hover) Ui.fillRounded(g, px + 5, sy, SIDEBAR - 10, 22, 3, 0xFF161B23);
			g.item(new ItemStack(e.icon()), px + 9, sy + 3);
			Ui.draw(g, font, e.shortName(), Ui.REGULAR, px + 29, sy + 4, sel || hover ? Ui.TEXT : Ui.TEXT_MUTED);
			Ui.draw(g, font, Format.separators(KillStats.totalKills(e.type())) + " Kills", Ui.SMALL, px + 29, sy + 13, Ui.TEXT_DIM);
			final SlayerEntry entry = e;
			addHotspot(g, px + 5, sy, SIDEBAR - 10, 22, mx, my, () -> {
				selected = entry;
				scroll = 0;
			});
			sy += 25;
		}

		// ---------- Inhalt: ein Kasten pro Tier
		int cx = px + SIDEBAR + 10;
		int cw = pw - SIDEBAR - 22;
		int top = py + TOP_BAR + 1;
		int bottom = py + ph - 2;
		g.enableScissor(px + SIDEBAR + 1, top, px + pw - 1, bottom);
		int y = top + 8 - (int) scroll;
		Ui.draw(g, font, selected.type(), Ui.HEADING, cx, y + 3, SlayerHud.bossColor(selected.type()));
		// Umschalter: Kill-Zeiten | Zeitanalyse
		int tabX = cx + cw;
		String[] tabs = {Lang.t("Zeitanalyse", "Time Analysis"), Lang.t("Kill-Zeiten", "Kill Times")};
		for (int i = 0; i < tabs.length; i++) {
			boolean isAnalysis = i == 0;
			int tw = Ui.width(font, tabs[i], Ui.SMALL) + 14;
			tabX -= tw;
			boolean sel = analysis == isAnalysis;
			boolean hover = my >= top && my < bottom && Ui.inside(mx, my, tabX, y + 2, tw, 15);
			Ui.box(g, tabX, y + 2, tw, 15, 4, sel ? 0xFF16243A : (hover ? Ui.TILE_HOVER : 0xFF151A22),
					sel ? Ui.TILE_ACTIVE_BORDER : (hover ? Ui.TILE_BORDER_HOVER : Ui.TILE_BORDER));
			Ui.drawCentered(g, font, tabs[i], Ui.SMALL, tabX + tw / 2, y + 6, sel ? Ui.TEXT : Ui.TEXT_MUTED, false);
			if (hover && !sel) {
				hotspots.add(new Ui.Hotspot(tabX, y + 2, tw, 15, () -> {
					analysis = isAnalysis;
					scroll = 0;
				}));
				g.requestCursor(CursorTypes.POINTING_HAND);
			}
			tabX -= 4;
		}
		y += 24;

		String[] tooltip = {null};
		if (analysis) {
			y = analysisContent(g, cx, y, cw, top, bottom, mx, my, tooltip);
		} else {
			List<Map.Entry<String, Stats>> tiers = KillStats.forType(selected.type());
			if (tiers.isEmpty()) {
				Ui.draw(g, font, Lang.t("Noch keine Kill-Zeiten.", "No kill times yet."), Ui.REGULAR, cx + 2, y, Ui.TEXT_MUTED);
				Ui.draw(g, font, Lang.t("Jeder Boss mit gemessener Kill-Zeit wird hier gespeichert.",
						"Every boss with a measured kill time is saved here."), Ui.SMALL, cx + 2, y + 13, Ui.TEXT_DIM);
				y += 30;
			}
			for (Map.Entry<String, Stats> e : tiers) {
				y = tierCard(g, e.getKey(), e.getValue(), cx, y, cw, top, bottom, mx, my, tooltip) + 6;
			}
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
		if (tooltip[0] != null) g.setComponentTooltipForNextFrame(font, List.of(Component.literal(tooltip[0])), mx, my);
	}

	/** Kasten für ein Tier: Kennzahlen und Balken der letzten Kills. @return y unter dem Kasten */
	private int tierCard(GuiGraphicsExtractor g, String category, Stats s, int x, int y, int w, int top, int bottom,
						 int mx, int my, String[] tooltip) {
		int h = 26 + SlayerPageScreen.STAT_H + 6 + CHART_H + 22;
		Ui.box(g, x, y, w, h, 5, Ui.TILE, Ui.TILE_BORDER);

		// Kopf: Tier, Anzahl Kills, Zurücksetzen
		String tier = "Tier " + category.substring(category.lastIndexOf(' ') + 1);
		Ui.draw(g, font, tier, Ui.SEMIBOLD, x + 8, y + 8, Ui.TEXT);
		Ui.draw(g, font, Format.separators(s.count) + " Kills", Ui.SMALL, x + 14 + Ui.width(font, tier, Ui.SEMIBOLD), y + 9, Ui.TEXT_MUTED);
		boolean confirming = category.equals(confirmReset);
		String reset = confirming ? Lang.t("Wirklich löschen?", "Really delete?") : Lang.t("Zurücksetzen", "Reset");
		int rw = Ui.width(font, reset, Ui.SMALL) + 12;
		int rx = x + w - rw - 8;
		boolean rHover = my >= top && my < bottom && Ui.inside(mx, my, rx, y + 5, rw, 15);
		Ui.box(g, rx, y + 5, rw, 15, 4, confirming ? 0xFF3A1418 : (rHover ? Ui.TILE_HOVER : 0xFF151A22),
				confirming ? 0xFFB33A48 : (rHover ? Ui.TILE_BORDER_HOVER : Ui.TILE_BORDER));
		Ui.drawCentered(g, font, reset, Ui.SMALL, rx + rw / 2, y + 9, confirming ? 0xFFFF8A96 : Ui.TEXT_MUTED, false);
		if (rHover) {
			hotspots.add(new Ui.Hotspot(rx, y + 5, rw, 15, () -> {
				if (category.equals(confirmReset) && System.currentTimeMillis() > confirmUntil - 3500) {
					KillStats.reset(category);
					confirmReset = null;
				} else {
					confirmReset = category;
					confirmUntil = System.currentTimeMillis() + 4000;
				}
			}));
			g.requestCursor(CursorTypes.POINTING_HAND);
		}

		// Kennzahlen in vier Feldern
		int sy = y + 26;
		int gap = 6;
		int fw = (w - 16 - gap * 3) / 4;
		statBox(g, x + 8, sy, fw, Lang.t("Bestzeit", "Best"), SlayerTracker.seconds(s.best), date(s.bestAt), GOLD);
		statBox(g, x + 8 + (fw + gap), sy, fw, Lang.t("Ø Gesamt", "Ø All time"), SlayerTracker.seconds(s.average()),
				Format.separators(s.count) + " Kills", Ui.TEXT);
		statBox(g, x + 8 + (fw + gap) * 2, sy, fw, Lang.t("Ø Letzte ", "Ø Last ") + s.recent.size(), SlayerTracker.seconds(s.recentAverage()),
				Lang.t("Durchschnitt", "Average"), Ui.TEXT);
		statBox(g, x + 8 + (fw + gap) * 3, sy, fw, Lang.t("Median", "Median"), SlayerTracker.seconds(s.recentMedian()),
				Lang.t("Letzte ", "Last ") + s.recent.size(), Ui.TEXT);

		// Balken der letzten Kills (älteste links), Linie = Durchschnitt der letzten Kills
		int chartX = x + 8, chartY = sy + SlayerPageScreen.STAT_H + 6, chartW = w - 16;
		Ui.draw(g, font, Lang.t("Letzte Kills", "Recent kills"), Ui.SMALL, chartX, chartY, Ui.TEXT_MUTED);
		int areaY = chartY + 11, areaH = CHART_H - 14;
		g.fill(chartX, areaY + areaH, chartX + chartW, areaY + areaH + 1, Ui.PANEL_BORDER);
		List<Double> recent = s.recent;
		double max = 0;
		for (double d : recent) max = Math.max(max, d);
		if (!recent.isEmpty() && max > 0) {
			int slot = Math.max(2, chartW / KillStats.RECENT);
			int barW = Math.max(1, slot - 1);
			int startX = chartX + chartW - slot * recent.size();
			double recentBest = Double.MAX_VALUE;
			for (double d : recent) recentBest = Math.min(recentBest, d);
			for (int i = 0; i < recent.size(); i++) {
				double v = recent.get(i);
				int bh = Math.max(1, (int) Math.round(areaH * v / max));
				int bxx = startX + i * slot;
				boolean hover = my >= top && my < bottom && Ui.inside(mx, my, bxx, areaY, slot, areaH + 1);
				int color = hover ? BAR_HOVER : (v == recentBest ? GOLD : BAR);
				g.fill(bxx, areaY + areaH - bh, bxx + barW, areaY + areaH, color);
				if (hover) {
					int nr = recent.size() - i;
					tooltip[0] = (nr == 1 ? Lang.t("Letzter Kill: ", "Last kill: ") : Lang.t("Vor " + nr + " Kills: ", nr + " kills ago: "))
							+ SlayerTracker.seconds(v);
				}
			}
			double avg = s.recentAverage();
			int ly = areaY + areaH - (int) Math.round(areaH * avg / max);
			for (int lx = startX; lx < chartX + chartW; lx += 4) g.fill(lx, ly, Math.min(lx + 2, chartX + chartW), ly + 1, GREEN);
			String scale = SlayerTracker.seconds(max);
			Ui.draw(g, font, scale, Ui.SMALL, chartX + chartW - Ui.width(font, scale, Ui.SMALL), chartY, Ui.TEXT_DIM);
		}
		// Legende
		int ly = y + h - 14;
		g.fill(x + 8, ly + 3, x + 14, ly + 4, GREEN);
		Ui.draw(g, font, Lang.t("Durchschnitt", "Average"), Ui.SMALL, x + 18, ly, Ui.TEXT_DIM);
		int lx = x + 26 + Ui.width(font, Lang.t("Durchschnitt", "Average"), Ui.SMALL);
		g.fill(lx, ly + 1, lx + 5, ly + 6, GOLD);
		Ui.draw(g, font, Lang.t("Schnellster der letzten Kills", "Fastest of the recent kills"), Ui.SMALL, lx + 9, ly, Ui.TEXT_DIM);
		return y + h;
	}

	// ------------------------------------------------------------------ Reiter "Zeitanalyse"

	private int analysisContent(GuiGraphicsExtractor g, int x, int y, int w, int top, int bottom, int mx, int my, String[] tooltip) {
		List<Map.Entry<String, TimeAnalysis.Stats>> tiers = TimeAnalysis.forType(selected.type());
		if (tiers.isEmpty()) {
			Ui.draw(g, font, Lang.t("Noch keine Zeitanalyse.", "No time analysis yet."), Ui.REGULAR, x + 2, y, Ui.TEXT_MUTED);
			Ui.draw(g, font, Lang.t("Jeder Kill, den du von Anfang an mitmachst, wird hier in Phasen aufgeteilt.",
					"Every kill you take part in from the start is split into phases here."), Ui.SMALL, x + 2, y + 13, Ui.TEXT_DIM);
			if (!io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig.get(
					io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerOptions.TA_ENABLED)) {
				Ui.draw(g, font, Lang.t("Die Zeitanalyse ist in den Einstellungen ausgeschaltet (Statistik → Zeitanalyse).",
						"Time analysis is turned off in the settings (Statistics → Time Analysis)."), Ui.SMALL, x + 2, y + 25, GOLD);
				y += 12;
			}
			return y + 30;
		}
		for (Map.Entry<String, TimeAnalysis.Stats> e : tiers) {
			y = analysisCard(g, e.getKey(), e.getValue(), x, y, w, top, bottom, mx, my, tooltip) + 6;
		}
		return y;
	}

	/** Kasten "Wo verlierst du Zeit?" für ein Tier: Ø aller gespeicherten Kills gegen Ø deiner 10 schnellsten. */
	private int analysisCard(GuiGraphicsExtractor g, String category, TimeAnalysis.Stats s, int x, int y, int w, int top, int bottom,
							 int mx, int my, String[] tooltip) {
		List<TimeAnalysis.Fight> fights = s.recent;
		TimeAnalysis.Fight all = TimeAnalysis.averageOf(fights);
		List<TimeAnalysis.Fight> fastestList = TimeAnalysis.fastest(fights, TimeAnalysis.TOP);
		TimeAnalysis.Fight top10 = TimeAnalysis.averageOf(fastestList);

		// Zeilen: alle Phasen, die vorkommen, sortiert nach dem Unterschied zu den schnellsten (größter Verlust oben)
		List<TimeAnalysis.Phase> rows = new ArrayList<>();
		for (TimeAnalysis.Phase p : TimeAnalysis.Phase.values()) {
			if (all.get(p) >= 0.05 || top10.get(p) >= 0.05) rows.add(p);
		}
		rows.sort((a, b) -> Double.compare(all.get(b) - top10.get(b), all.get(a) - top10.get(a)));

		int rowH = 12;
		int h = 26 + 16 + 14 + rows.size() * rowH + 8 + 24;
		Ui.box(g, x, y, w, h, 5, Ui.TILE, Ui.TILE_BORDER);

		// Kopf
		String tier = "Tier " + category.substring(category.lastIndexOf(' ') + 1);
		Ui.draw(g, font, tier, Ui.SEMIBOLD, x + 8, y + 8, Ui.TEXT);
		Ui.draw(g, font, fights.size() + Lang.t(" analysierte Kills", " analysed kills"), Ui.SMALL,
				x + 14 + Ui.width(font, tier, Ui.SEMIBOLD), y + 9, Ui.TEXT_MUTED);
		String key = "ta:" + category;
		boolean confirming = key.equals(confirmReset);
		String reset = confirming ? Lang.t("Wirklich löschen?", "Really delete?") : Lang.t("Zurücksetzen", "Reset");
		int rw = Ui.width(font, reset, Ui.SMALL) + 12;
		int rx = x + w - rw - 8;
		boolean rHover = my >= top && my < bottom && Ui.inside(mx, my, rx, y + 5, rw, 15);
		Ui.box(g, rx, y + 5, rw, 15, 4, confirming ? 0xFF3A1418 : (rHover ? Ui.TILE_HOVER : 0xFF151A22),
				confirming ? 0xFFB33A48 : (rHover ? Ui.TILE_BORDER_HOVER : Ui.TILE_BORDER));
		Ui.drawCentered(g, font, reset, Ui.SMALL, rx + rw / 2, y + 9, confirming ? 0xFFFF8A96 : Ui.TEXT_MUTED, false);
		if (rHover) {
			hotspots.add(new Ui.Hotspot(rx, y + 5, rw, 15, () -> {
				if (key.equals(confirmReset) && System.currentTimeMillis() > confirmUntil - 3500) {
					TimeAnalysis.reset(category);
					confirmReset = null;
				} else {
					confirmReset = key;
					confirmUntil = System.currentTimeMillis() + 4000;
				}
			}));
			g.requestCursor(CursorTypes.POINTING_HAND);
		}

		// Balken: Ø-Aufteilung eines Kills
		int bx = x + 8, by = y + 26, bw = w - 16, bh = 10;
		double total = Math.max(0.01, all.total);
		int cur = bx;
		for (TimeAnalysis.Phase p : TimeAnalysis.Phase.values()) {
			double v = all.get(p);
			if (v < 0.05) continue;
			int segW = (int) Math.round(bw * v / total);
			if (cur + segW > bx + bw) segW = bx + bw - cur;
			if (segW <= 0) continue;
			g.fill(cur, by, cur + segW, by + bh, p.color);
			if (my >= top && my < bottom && Ui.inside(mx, my, cur, by, segW, bh)) {
				tooltip[0] = p.label() + ": Ø " + SlayerTracker.seconds(v) + " (" + Math.round(v * 100 / total) + " %)";
			}
			cur += segW;
		}

		// Tabelle
		int ty = by + bh + 8;
		int c1 = x + 8, c2 = x + w * 45 / 100, c3 = x + w * 64 / 100, c4 = x + w - 10;
		Ui.draw(g, font, "Phase", Ui.SMALL, c1, ty, Ui.TEXT_DIM);
		String hAll = Lang.t("Ø Letzte ", "Ø Last ") + fights.size();
		String hTop = Lang.t("Ø Schnellste ", "Ø Fastest ") + fastestList.size();
		String hDiff = Lang.t("Unterschied", "Difference");
		Ui.draw(g, font, hAll, Ui.SMALL, c2, ty, Ui.TEXT_DIM);
		Ui.draw(g, font, hTop, Ui.SMALL, c3, ty, Ui.TEXT_DIM);
		Ui.draw(g, font, hDiff, Ui.SMALL, c4 - Ui.width(font, hDiff, Ui.SMALL), ty, Ui.TEXT_DIM);
		int ry = ty + 14;
		for (int i = 0; i < rows.size(); i++) {
			TimeAnalysis.Phase p = rows.get(i);
			double a = all.get(p), t = top10.get(p), d = a - t;
			if (my >= top && my < bottom && Ui.inside(mx, my, x + 4, ry - 2, w - 8, rowH)) {
				g.fill(x + 4, ry - 2, x + w - 4, ry - 2 + rowH, 0xFF161B23);
				tooltip[0] = phaseHint(p);
			}
			g.fill(c1, ry + 1, c1 + 6, ry + 7, p.color);
			Ui.draw(g, font, p.label(), Ui.SMALL, c1 + 10, ry, i == 0 && d > 0.3 ? Ui.TEXT : Ui.TEXT_MUTED);
			Ui.draw(g, font, SlayerTracker.seconds(a), Ui.SMALL, c2, ry, Ui.TEXT);
			Ui.draw(g, font, SlayerTracker.seconds(t), Ui.SMALL, c3, ry, Ui.TEXT_MUTED);
			String diff = (d >= 0 ? "+" : "−") + SlayerTracker.seconds(Math.abs(d));
			int dc = d > 0.3 ? 0xFFFF8A96 : d < -0.3 ? GREEN : Ui.TEXT_DIM;
			Ui.draw(g, font, diff, Ui.SMALL, c4 - Ui.width(font, diff, Ui.SMALL), ry, dc);
			ry += rowH;
		}

		// Zusammenfassung
		int sy = ry + 6;
		g.fill(x + 8, sy - 3, x + w - 8, sy - 2, Ui.PANEL_BORDER);
		String sum = Lang.t("Ø Kill ", "Ø kill ") + SlayerTracker.seconds(all.total) + Lang.t("  ·  Schnellste ", "  ·  fastest ")
				+ SlayerTracker.seconds(top10.total);
		if (all.dps() > 0) sum += Lang.t("  ·  Ø Schaden/s ", "  ·  Ø damage/s ") + Format.fixedShort(all.dps())
				+ (top10.dps() > 0 ? " (" + Format.fixedShort(top10.dps()) + ")" : "");
		Ui.drawClipped(g, font, sum, Ui.SMALL, x + 8, sy, Ui.TEXT_MUTED, w - 16);
		String verdict;
		int vc;
		if (fights.size() < 5) {
			verdict = Lang.t("Ab 5 Kills wird der Vergleich aussagekräftig.", "From 5 kills on the comparison becomes meaningful.");
			vc = Ui.TEXT_DIM;
		} else if (!rows.isEmpty() && all.get(rows.getFirst()) - top10.get(rows.getFirst()) > 0.3) {
			TimeAnalysis.Phase worst = rows.getFirst();
			verdict = Lang.t("Hier verlierst du am meisten Zeit: ", "This is where you lose the most time: ") + worst.label()
					+ " (+" + SlayerTracker.seconds(all.get(worst) - top10.get(worst)) + Lang.t(" pro Kill)", " per kill)");
			vc = GOLD;
		} else {
			verdict = Lang.t("Deine Kills sind gleichmäßig – kaum Unterschied zu deinen schnellsten.",
					"Your kills are consistent – hardly any difference to your fastest.");
			vc = GREEN;
		}
		Ui.drawClipped(g, font, verdict, Ui.SMALL, x + 8, sy + 11, vc, w - 16);
		return y + h;
	}

	/** Erklärung einer Phase (Tooltip in der Tabelle). */
	private static String phaseHint(TimeAnalysis.Phase p) {
		return switch (p) {
			case DAMAGE -> Lang.t("Schaden: das Leben des Bosses sinkt.", "Damage: the boss's health is dropping.");
			case IDLE -> Lang.t("Kein Schaden: Boss angreifbar, aber sein Leben sinkt seit über 1,5 s nicht (laufen, Waffe wechseln, verfehlen …).",
					"No damage: the boss can be hit, but its health has not dropped for over 1.5 s (walking, switching weapons, missing …).");
			case GONE -> Lang.t("Boss weg: dein Boss war nicht zu sehen (z. B. Phasenwechsel oder zu weit weg).",
					"Boss gone: your boss could not be seen (e.g. phase change or too far away).");
			case OTHER -> Lang.t("Sonstiges: Rest der Kill-Zeit, der keiner Phase zugeordnet werden konnte.",
					"Other: rest of the kill time that could not be assigned to a phase.");
			default -> p.label() + Lang.t(": Boss geschützt (Hypixel-Mechanik).", ": boss protected (Hypixel mechanic).");
		};
	}

	private void statBox(GuiGraphicsExtractor g, int x, int y, int w, String label, String value, String sub, int valueColor) {
		SlayerPageScreen.drawStatBox(g, font, x, y, w, label, value, sub, valueColor);
	}

	/** "Heute" bzw. Datum der Bestzeit. */
	private static String date(long millis) {
		if (millis <= 0) return "";
		ZoneId zone = ZoneId.systemDefault();
		ZonedDateTime t = Instant.ofEpochMilli(millis).atZone(zone);
		if (t.toLocalDate().equals(LocalDate.now(zone))) return Lang.t("Heute, ", "Today, ")
				+ t.format(DateTimeFormatter.ofPattern(Lang.german() ? "HH:mm" : "h:mm a", java.util.Locale.US));
		return t.format(DateTimeFormatter.ofPattern(Lang.german() ? "dd.MM.yyyy" : "MM/dd/yyyy"));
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
