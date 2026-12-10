package io.github.virtualplaygroundv1.hypixelslayer.client.gui;

import io.github.virtualplaygroundv1.hypixelslayer.client.HypixelSlayerClient;
import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/** Startseite des Mod-Menüs (/slayer). */
public class SlayerHomeScreen extends Screen {
	private final List<Ui.Hotspot> hotspots = new ArrayList<>();
	/** Bildschirm, zu dem "Schließen" zurückkehrt (z. B. Mod Menu), oder null = zurück ins Spiel. */
	private final Screen parent;

	public SlayerHomeScreen() {
		this(null);
	}

	public SlayerHomeScreen(Screen parent) {
		super(Component.literal("Hypixel Slayer"));
		this.parent = parent;
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float partialTick) {
		super.extractRenderState(g, mx, my, partialTick);
		hotspots.clear();

		int pw = Math.min(width - 20, 460);
		int ph = Math.min(height - 16, 382);
		int px = (width - pw) / 2;
		int py = (height - ph) / 2;

		// Hauptfenster
		Ui.box(g, px, py, pw, ph, 6, Ui.PANEL, Ui.PANEL_BORDER);

		// Kopfbereich mit Farbverlauf und schrägem Lichtstreifen
		int hh = 74;
		Ui.fillRoundedTop(g, px + 1, py + 1, pw - 2, 5, 5, Ui.HEADER_TOP);
		g.fillGradient(px + 1, py + 6, px + pw - 1, py + hh, Ui.HEADER_TOP, Ui.HEADER_BOTTOM);
		for (int row = 0; row < hh - 1; row++) {
			int start = px + pw / 2 + (hh - row) * 2 / 3;
			int end = Math.min(start + pw / 3, px + pw - 1);
			if (end > start) g.fill(start, py + 1 + row, end, py + 2 + row, 0x0CFFFFFF);
		}
		g.fill(px + 1, py + hh, px + pw - 1, py + hh + 1, Ui.PANEL_BORDER);

		// Logo: runder Kreis mit Schwert
		int iconSize = 46;
		int ix = px + 14, iy = py + (hh - iconSize) / 2;
		Ui.box(g, ix, iy, iconSize, iconSize, iconSize / 2, 0xFF0B1820, 0xFF2A8FA8);
		g.pose().pushMatrix();
		g.pose().translate(ix + iconSize / 2f, iy + iconSize / 2f);
		g.pose().scale(1.6f, 1.6f);
		g.item(new ItemStack(Items.DIAMOND_SWORD), -8, -8);
		g.pose().popMatrix();

		// Titeltexte
		int tx = ix + iconSize + 14;
		int textMax = px + pw - 24 - tx;
		// Hinweis: Die große Titelschrift wird oberhalb ihrer y-Position gezeichnet, daher der größere Abstand.
		Ui.drawSpaced(g, font, "HYPIXEL SKYBLOCK · SLAYER", Ui.SEMIBOLD, tx, py + 9, Ui.CYAN, 1);
		Ui.drawClipped(g, font, "Hypixel Slayer", Ui.TITLE, tx, py + 29, Ui.TEXT, textMax);
		Ui.drawClipped(g, font, Lang.t("Tracker, Overlays und Hilfen für deine Slayer-Quests.", "Trackers, overlays and helpers for your slayer quests."),
				Ui.REGULAR, tx, py + 43, 0xFFC9D1DB, textMax);

		int pillY = py + 55;
		int pillX = tx;
		pillX += Ui.pill(g, font, "Slayer " + HypixelSlayerClient.version(), pillX, pillY, Ui.BLUE, Ui.BLUE_BORDER, Ui.TEXT) + 5;
		pillX += Ui.pill(g, font, "Minecraft 26.2", pillX, pillY, 0xFF1A2130, 0xFF2A3344, 0xFFC9D1DB) + 5;
		Ui.pill(g, font, SlayerConfig.OPTIONS.size() + Lang.t(" Einstellungen", " settings"), pillX, pillY, 0xFF1A2130, 0xFF2A3344, 0xFFC9D1DB);

		// Schließen-Knopf
		closeButton(g, px + pw - 16, py + 7, mx, my, this::onClose);

		// Kacheln
		int gap = 8;
		int x0 = px + 12;
		int aw = pw - 24;
		int y = py + hh + 10;
		int tileH = 48;

		// Reihe 1: Einstellungen und Overlays · Reihe 2: Profit-Tracker und Profit-Historie
		int half = (aw - gap) / 2;
		tile(g, x0, y, half, tileH, Items.COMPARATOR, Lang.t("Einstellungen", "Settings"),
				Lang.t("Alle " + SlayerConfig.OPTIONS.size() + " Einstellungen auf einen Blick", "All " + SlayerConfig.OPTIONS.size() + " settings at a glance"),
				true, null, mx, my, () -> minecraft.gui.setScreen(new SlayerSettingsScreen(this)));
		tile(g, x0 + half + gap, y, aw - half - gap, tileH, Items.PAINTING, Lang.t("Overlays verschieben", "Move Overlays"),
				Lang.t("Position und Größe der Anzeigen ändern", "Change position and size of the overlays"),
				false, null, mx, my, () -> minecraft.gui.setScreen(new SlayerHudEditorScreen(this)));

		y += tileH + gap;
		int third2 = (aw - gap * 2) / 3;
		tile(g, x0, y, third2, tileH, Items.GOLD_INGOT, Lang.t("Profit-Tracker", "Profit Tracker"),
				Lang.t("Drops, Kosten, Profit/h", "Drops, costs, profit/h"),
				false, null, mx, my, () -> minecraft.gui.setScreen(new SlayerSettingsScreen(this, "Profit")));
		tile(g, x0 + (third2 + gap) * 2, y, aw - (third2 + gap) * 2, tileH, Items.DIAMOND_SWORD, Lang.t("Carrys", "Carries"),
				Lang.t("Kunden und Einnahmen", "Customers and earnings"),
				false, null, mx, my, () -> minecraft.gui.setScreen(new SlayerCarryScreen(this)));
		tile(g, x0 + third2 + gap, y, third2, tileH, Items.WRITABLE_BOOK, Lang.t("Profit-Historie", "Profit History"),
				Lang.t("Letzte 10 Sessions", "Last 10 sessions"),
				false, null, mx, my, () -> minecraft.gui.setScreen(new SlayerHistoryScreen(this)));

		y += tileH + gap;
		int third = (aw - gap * 2) / 3;
		tile(g, x0, y, third, tileH, Items.CLOCK, Lang.t("Kill-Zeiten", "Kill Times"),
				Lang.t("Bestzeit, Ø, Median", "Best, average, median"),
				false, null, mx, my, () -> minecraft.gui.setScreen(new SlayerKillStatsScreen(this)));
		tile(g, x0 + third + gap, y, third, tileH, Items.COBWEB, Lang.t("Cocoon-Bilanz", "Cocoon Balance"),
				Lang.t("Gesparte Coins und Zeit", "Saved coins and time"),
				false, null, mx, my, () -> minecraft.gui.setScreen(new SlayerCocoonScreen(this)));
		tile(g, x0 + (third + gap) * 2, y, aw - (third + gap) * 2, tileH, Items.RABBIT_FOOT, Lang.t("Glücks-Meter", "Luck Meter"),
				Lang.t("Erwartete gegen echte Drops", "Expected vs. actual drops"),
				false, null, mx, my, () -> minecraft.gui.setScreen(new SlayerLuckScreen(this)));

		// Reihe 4: Boss-Hilfe (daneben ist Platz für zwei weitere Kacheln)
		y += tileH + gap;
		tile(g, x0, y, third, tileH, Items.ENDER_EYE, Lang.t("Boss-Hilfe", "Boss Helper"),
				Lang.t("Phasen, Hitbox, Warnungen", "Phases, hitbox, warnings"),
				false, null, mx, my, () -> minecraft.gui.setScreen(new SlayerSettingsScreen(this, "Boss-Hilfen")));
		// Geplant, noch ohne Funktion (nicht klickbar)
		tile(g, x0 + third + gap, y, third, tileH, Items.DIAMOND_CHESTPLATE, Lang.t("Slayer-Gear-Helfer", "Slayer Gear Helper"),
				Lang.t("Kommt bald", "Coming soon"), false, null, mx, my, null);
		tile(g, x0 + (third + gap) * 2, y, aw - (third + gap) * 2, tileH, Items.KNOWLEDGE_BOOK, Lang.t("Slayer-Guides", "Slayer Guides"),
				Lang.t("Kommt bald", "Coming soon"), false, null, mx, my, null);

		// Reihe 5: Level-Prognose, Bank-Wächter, Verkaufen
		y += tileH + gap;
		tile(g, x0, y, third, tileH, Items.EXPERIENCE_BOTTLE, Lang.t("Level-Prognose", "Level Forecast"),
				Lang.t("Bosse bis zum Level-Up", "Bosses to level up"),
				false, null, mx, my, () -> minecraft.gui.setScreen(new SlayerLevelScreen(this)));
		tile(g, x0 + third + gap, y, third, tileH, Items.CHEST, Lang.t("Bank-Wächter", "Bank Guard"),
				Lang.t("Auto-Slayer und Limits", "Auto-slayer and limits"),
				false, null, mx, my, () -> minecraft.gui.setScreen(new SlayerBankScreen(this)));
		tile(g, x0 + (third + gap) * 2, y, aw - (third + gap) * 2, tileH, Items.EMERALD, Lang.t("Verkaufen", "Selling"),
				Lang.t("Bester Verkaufsweg", "Best way to sell"),
				false, null, mx, my, () -> minecraft.gui.setScreen(new SlayerSellScreen(this)));

		// Fußzeile
		String footer = "Hypixel Slayer " + HypixelSlayerClient.version() + " · Fabric";
		Ui.draw(g, font, footer, Ui.SMALL, px + (pw - Ui.width(font, footer, Ui.SMALL)) / 2, py + ph - 14, Ui.TEXT_DIM);
	}

	private void tile(GuiGraphicsExtractor g, int x, int y, int w, int h, Item icon, String title, String desc,
					  boolean highlighted, String badge, int mx, int my, Runnable action) {
		boolean hover = action != null && Ui.inside(mx, my, x, y, w, h);
		int fill = highlighted ? (hover ? Ui.TILE_ACTIVE_HOVER : Ui.TILE_ACTIVE) : (hover ? Ui.TILE_HOVER : Ui.TILE);
		// Rot umrandet = noch nicht aktiv ("Kommt bald")
		int border = action == null ? 0xFFB33A44 : highlighted ? Ui.TILE_ACTIVE_BORDER : (hover ? Ui.TILE_BORDER_HOVER : Ui.TILE_BORDER);
		Ui.box(g, x, y, w, h, 5, fill, border);

		int is = 28;
		int ix = x + 10, iy = y + (h - is) / 2;
		Ui.box(g, ix, iy, is, is, is / 2, Ui.ICON_BG, Ui.ICON_BORDER);
		g.item(new ItemStack(icon), ix + (is - 16) / 2, iy + (is - 16) / 2);

		int tx = ix + is + 10;
		int maxW = x + w - tx - (highlighted ? 24 : 8) - (badge != null ? 34 : 0);
		// Beschreibung auf bis zu zwei Zeilen umbrechen; Titel + Text senkrecht in der Kachel zentrieren
		int descW = x + w - tx - (highlighted ? 24 : 8);
		String line1 = desc, line2 = null;
		if (Ui.width(font, desc, Ui.SMALL) > descW) {
			String[] words = desc.split(" ");
			StringBuilder first = new StringBuilder();
			int i = 0;
			for (; i < words.length; i++) {
				String next = first.length() == 0 ? words[i] : first + " " + words[i];
				if (first.length() > 0 && Ui.width(font, next, Ui.SMALL) > descW) break;
				first.setLength(0);
				first.append(next);
			}
			line1 = first.toString();
			if (i < words.length) line2 = String.join(" ", java.util.Arrays.copyOfRange(words, i, words.length));
		}
		int blockH = line2 == null ? 22 : 33;
		int ty = y + (h - blockH) / 2;
		// Kacheln ohne Funktion ("Kommt bald") etwas blasser
		int titleColor = action != null ? Ui.TEXT : Ui.TEXT_MUTED;
		int descColor = action != null ? Ui.TEXT_MUTED : Ui.TEXT_DIM;
		Ui.drawClipped(g, font, title, Ui.SEMIBOLD, tx, ty, titleColor, maxW);
		Ui.drawClipped(g, font, line1, Ui.SMALL, tx, ty + 12, descColor, descW);
		if (line2 != null) Ui.drawClipped(g, font, line2, Ui.SMALL, tx, ty + 23, descColor, descW);

		if (highlighted) {
			g.text(font, Component.literal("→"), x + w - 18, y + (h - 8) / 2, hover ? Ui.TEXT : 0xFFB8C4D4, false);
		}
		if (badge != null) {
			int bw = Ui.width(font, badge, Ui.SMALL) + 10;
			Ui.box(g, x + w - bw - 6, y + 6, bw, 12, 4, 0xFF1C222C, 0xFF3A4352);
			Ui.draw(g, font, badge, Ui.SMALL, x + w - bw + -1, y + 9, Ui.TEXT_MUTED);
		}
		if (action != null) {
			hotspots.add(new Ui.Hotspot(x, y, w, h, action));
			if (hover) g.requestCursor(CursorTypes.POINTING_HAND);
		}
	}

	private void closeButton(GuiGraphicsExtractor g, int x, int y, int mx, int my, Runnable action) {
		boolean hover = Ui.inside(mx, my, x - 4, y - 3, 14, 14);
		Ui.draw(g, font, "x", Ui.SEMIBOLD, x, y, hover ? Ui.TEXT : Ui.TEXT_MUTED);
		hotspots.add(new Ui.Hotspot(x - 4, y - 3, 14, 14, action));
		if (hover) g.requestCursor(CursorTypes.POINTING_HAND);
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
	public boolean isPauseScreen() {
		return false;
	}
}
