package io.github.virtualplaygroundv1.hypixelslayer.client.gui;

import io.github.virtualplaygroundv1.hypixelslayer.client.gui.SlayerHistoryScreen.SlayerEntry;
import io.github.virtualplaygroundv1.hypixelslayer.client.hud.SlayerHud;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SlayerProfitTracker;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Gemeinsamer Rahmen der Statistik-Seiten (Cocoon-Bilanz, Glücks-Meter): obere Leiste mit Zurück, Titel,
 * Einstellungen und Schließen, links die Slayer-Auswahl, rechts scrollbarer Inhalt.
 */
public abstract class SlayerPageScreen extends Screen {
	protected static final int TOP_BAR = 26;
	protected static final int SIDEBAR = 112;
	protected static final int GREEN = 0xFF4ADE80;
	protected static final int RED = 0xFFFF4D5E;
	protected static final int GOLD = 0xFFFFB547;

	private final Screen parent;
	protected final List<Ui.Hotspot> hotspots = new ArrayList<>();
	protected SlayerEntry selected;
	private double scroll = 0;
	private int maxScroll = 0;
	/** Tooltip für dieses Bild (wird vom Inhalt gesetzt). */
	protected String tooltip;
	protected int mouseTop, mouseBottom;

	protected SlayerPageScreen(Screen parent) {
		super(Component.literal("Hypixel Slayer"));
		this.parent = parent;
		String current = SlayerProfitTracker.category();
		selected = SlayerHistoryScreen.SLAYERS.getFirst();
		for (SlayerEntry e : SlayerHistoryScreen.SLAYERS) if (!current.isEmpty() && current.startsWith(e.type())) selected = e;
	}

	protected abstract String title();

	/** Kategorie, die der Knopf "Einstellungen" öffnet. */
	protected String settingsCategory() {
		return "Statistik";
	}

	protected abstract String hint();

	/** Zweite Zeile in der Slayer-Liste, z. B. "12 Cocoons". */
	protected abstract String sidebarInfo(SlayerEntry e);

	/** Zeichnet den Inhalt ab y. @return y unter dem Inhalt */
	protected abstract int content(GuiGraphicsExtractor g, int x, int y, int w, int mx, int my);

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float partialTick) {
		super.extractRenderState(g, mx, my, partialTick);
		hotspots.clear();
		tooltip = null;

		int pw = Math.min(width - 20, 500);
		int ph = Math.min(height - 16, 310);
		int px = (width - pw) / 2;
		int py = (height - ph) / 2;
		Ui.box(g, px, py, pw, ph, 6, Ui.PANEL, Ui.PANEL_BORDER);

		// Obere Leiste
		boolean backHover = Ui.inside(mx, my, px + 6, py + 5, 16, 16);
		Ui.draw(g, font, "<", Ui.SEMIBOLD, px + 11, py + 9, backHover ? Ui.TEXT : Ui.TEXT_MUTED);
		addHotspot(g, px + 6, py + 5, 16, 16, mx, my, this::onClose);
		Ui.draw(g, font, title(), Ui.SEMIBOLD, px + 28, py + 9, Ui.CYAN);

		int bx = topButton(g, io.github.virtualplaygroundv1.hypixelslayer.client.Lang.t("Einstellungen", "Settings"), px + pw - 28, py, mx, my,
				() -> minecraft.gui.setScreen(new SlayerSettingsScreen(this, settingsCategory())));
		bx = topButton(g, io.github.virtualplaygroundv1.hypixelslayer.client.Lang.t("Als CSV exportieren", "Export as CSV"), bx - 5, py, mx, my,
				io.github.virtualplaygroundv1.hypixelslayer.client.export.CsvExport::exportAll);
		int hintX = px + 28 + Ui.width(font, title(), Ui.SEMIBOLD) + 10;
		Ui.drawClipped(g, font, hint(), Ui.SMALL, hintX, py + 10, Ui.TEXT_DIM, bx - 8 - hintX);

		boolean closeHover = Ui.inside(mx, my, px + pw - 20, py + 5, 14, 16);
		Ui.draw(g, font, "x", Ui.SEMIBOLD, px + pw - 16, py + 9, closeHover ? Ui.TEXT : Ui.TEXT_MUTED);
		addHotspot(g, px + pw - 20, py + 5, 14, 16, mx, my, () -> minecraft.gui.setScreen(null));
		g.fill(px + 1, py + TOP_BAR, px + pw - 1, py + TOP_BAR + 1, Ui.PANEL_BORDER);

		// Slayer-Auswahl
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
			Ui.draw(g, font, sidebarInfo(e), Ui.SMALL, px + 29, sy + 13, Ui.TEXT_DIM);
			final SlayerEntry entry = e;
			addHotspot(g, px + 5, sy, SIDEBAR - 10, 22, mx, my, () -> {
				selected = entry;
				scroll = 0;
			});
			sy += 25;
		}

		// Inhalt
		int cx = px + SIDEBAR + 10;
		int cw = pw - SIDEBAR - 22;
		int top = py + TOP_BAR + 1;
		int bottom = py + ph - 2;
		mouseTop = top;
		mouseBottom = bottom;
		g.enableScissor(px + SIDEBAR + 1, top, px + pw - 1, bottom);
		int y = top + 8 - (int) scroll;
		Ui.draw(g, font, selected.type(), Ui.HEADING, cx, y + 3, SlayerHud.bossColor(selected.type()));
		y += 24;
		y = content(g, cx, y, cw, mx, my);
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
		if (tooltip != null) {
			List<Component> lines = new ArrayList<>();
			for (String l : tooltip.split("\n")) lines.add(Component.literal(l));
			g.setComponentTooltipForNextFrame(font, lines, mx, my);
		}
	}

	/** Knopf in der oberen Leiste, rechtsbündig an rightX. @return seine linke Kante */
	protected int topButton(GuiGraphicsExtractor g, String label, int rightX, int py, int mx, int my, Runnable action) {
		return drawTopButton(g, font, hotspots, label, rightX, py, mx, my, action);
	}

	public static int drawTopButton(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font, List<Ui.Hotspot> hotspots,
									String label, int rightX, int py, int mx, int my, Runnable action) {
		int bw = Ui.width(font, label, Ui.SMALL) + 14;
		int bx = rightX - bw;
		boolean hover = Ui.inside(mx, my, bx, py + 5, bw, 16);
		Ui.box(g, bx, py + 5, bw, 16, 4, hover ? Ui.TILE_HOVER : Ui.TILE, hover ? Ui.TILE_BORDER_HOVER : Ui.TILE_BORDER);
		Ui.drawCentered(g, font, label, Ui.SMALL, bx + bw / 2, py + 9, Ui.TEXT, false);
		hotspots.add(new Ui.Hotspot(bx, py + 5, bw, 16, action));
		if (hover) g.requestCursor(CursorTypes.POINTING_HAND);
		return bx;
	}

	/** Maus über einem Bereich im scrollbaren Inhalt? */
	protected boolean hovered(int mx, int my, int x, int y, int w, int h) {
		return my >= mouseTop && my < mouseBottom && Ui.inside(mx, my, x, y, w, h);
	}

	/** Höhe eines Kennzahl-Felds (genug Platz für die Unterlängen der untersten Zeile). */
	public static final int STAT_H = 38;

	/** Kennzahl-Feld wie auf der Kill-Zeiten-Seite. */
	protected void statBox(GuiGraphicsExtractor g, int x, int y, int w, String label, String value, String sub, int valueColor) {
		drawStatBox(g, font, x, y, w, label, value, sub, valueColor);
	}

	public static void drawStatBox(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font, int x, int y, int w,
								   String label, String value, String sub, int valueColor) {
		Ui.box(g, x, y, w, STAT_H, 4, 0xFF0F1319, Ui.TILE_BORDER);
		Ui.drawClipped(g, font, label, Ui.SMALL, x + 7, y + 6, Ui.TEXT_MUTED, w - 14);
		Ui.drawClipped(g, font, value, Ui.SEMIBOLD, x + 7, y + 16, valueColor, w - 14);
		Ui.drawClipped(g, font, sub, Ui.SMALL, x + 7, y + 27, Ui.TEXT_DIM, w - 14);
	}

	protected void addHotspot(GuiGraphicsExtractor g, int x, int y, int w, int h, int mx, int my, Runnable action) {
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
