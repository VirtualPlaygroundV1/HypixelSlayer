package io.github.virtualplaygroundv1.hypixelslayer.client.gui;

import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;
import io.github.virtualplaygroundv1.hypixelslayer.client.gui.SlayerHistoryScreen.SlayerEntry;
import io.github.virtualplaygroundv1.hypixelslayer.client.hud.SlayerHud;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.Format;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SellAssistant;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SellAssistant.Held;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SellAssistant.Option;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SellAssistant.Place;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Verkaufs-Assistent (/slayer sell): alle Slayer-Drops im Inventar mit bestem Verkaufsweg und Gesamtwert. */
public class SlayerSellScreen extends SlayerPageScreen {
	private static final int ROW = 12;
	/** Inventar wird nur zweimal pro Sekunde neu gelesen. */
	private List<Held> cache = List.of();
	private long cacheAt = 0;

	public SlayerSellScreen(Screen parent) {
		super(parent);
	}

	@Override
	protected String title() {
		return Lang.t("Verkaufen", "Selling");
	}

	@Override
	protected String hint() {
		return Lang.t("Slayer-Drops im Inventar, bester Verkaufsweg", "Slayer drops in your inventory, best way to sell");
	}

	@Override
	protected String settingsCategory() {
		return "Profit-Tracker";
	}

	private List<Held> held() {
		if (System.currentTimeMillis() - cacheAt > 500) {
			cache = SellAssistant.inventory();
			cacheAt = System.currentTimeMillis();
		}
		return cache;
	}

	@Override
	protected String sidebarInfo(SlayerEntry e) {
		double sum = 0;
		int n = 0;
		for (Held h : held()) {
			if (!e.type().equals(h.type())) continue;
			n++;
			if (h.best() != null) sum += h.best().net();
		}
		return n == 0 ? Lang.t("keine Drops", "no drops") : Format.fixedShort(sum) + " · " + n + (n == 1 ? " Item" : " Items");
	}

	@Override
	protected int content(GuiGraphicsExtractor g, int x, int y, int w, int mx, int my) {
		List<Held> all = held();
		y = overview(g, all, x, y, w) + 10;

		// ---------- Tabelle für den gewählten Slayer
		Ui.draw(g, font, Lang.t("Drops dieses Slayers", "Drops of this slayer"), Ui.SEMIBOLD, x + 2, y, SlayerHud.bossColor(selected.type()));
		y += 13;
		int[] col = {x + 4, x + w * 52 / 100, x + w * 80 / 100, x + w - 4};
		Ui.draw(g, font, "Item", Ui.SMALL, col[0], y, Ui.TEXT_MUTED);
		right(g, Lang.t("Menge", "Amount"), col[1], y, Ui.TEXT_MUTED);
		Ui.draw(g, font, Lang.t("Bester Weg", "Best way"), Ui.SMALL, col[1] + 10, y, Ui.TEXT_MUTED);
		right(g, Lang.t("Wert", "Value"), col[3], y, Ui.TEXT_MUTED);
		y += 11;
		g.fill(x, y, x + w, y + 1, Ui.PANEL_BORDER);
		y += 3;
		int shown = 0;
		for (Held h : all) {
			if (!selected.type().equals(h.type())) continue;
			shown++;
			Option best = h.best();
			if (hovered(mx, my, x, y - 1, w, ROW)) {
				Ui.fillRounded(g, x, y - 2, w, ROW, 2, 0xFF161B23);
				tooltip = tooltipFor(h);
			}
			Ui.drawClipped(g, font, h.name() + (h.soulbound() ? " (Soulbound)" : ""), Ui.SMALL, col[0], y, Ui.TEXT, col[1] - col[0] - 34);
			right(g, Format.separators(h.amount()) + "x", col[1], y, Ui.TEXT_MUTED);
			Ui.drawClipped(g, font, best != null ? shortPlace(best.place()) : Lang.t("kein Angebot", "no offer"), Ui.SMALL, col[1] + 10, y,
					best != null ? Ui.TEXT : Ui.TEXT_DIM, col[3] - col[1] - 64);
			right(g, best != null ? Format.fixedShort(best.net()) : "–", col[3], y, best != null ? GOLD : Ui.TEXT_DIM);
			y += ROW;
		}
		if (shown == 0) {
			Ui.draw(g, font, Lang.t("Keine Drops dieses Slayers im Inventar.", "No drops of this slayer in your inventory."), Ui.SMALL, x + 4, y, Ui.TEXT_DIM);
			y += ROW;
		}
		y += 6;
		for (String line : Ui.wrap(font, Lang.t(
				"Werte nach Steuern: Bazaar 1,25 %, Auktionshaus 1–2,5 % Einstellgebühr plus 1 % beim Abholen über 1M. "
						+ "Bazaar-Items haben nur Bazaar-Wege, alle anderen nur das Auktionshaus. NPC nur, wenn der Händler das Item kauft. "
						+ "Items in den Sacks werden nicht mitgezählt.",
				"Values after taxes: bazaar 1.25 %, auction house 1–2.5 % listing fee plus 1 % on claiming above 1M. "
						+ "Bazaar items only have bazaar options, all others only the auction house. NPC only if the merchant buys the item. "
						+ "Items in your sacks are not counted."), Ui.SMALL, w)) {
			Ui.draw(g, font, line, Ui.SMALL, x, y, Ui.TEXT_DIM);
			y += 10;
		}
		return y;
	}

	/** Gesamtwert aller Slayer-Drops im Inventar, aufgeteilt nach bestem Verkaufsweg. */
	private int overview(GuiGraphicsExtractor g, List<Held> all, int x, int y, int w) {
		double total = 0;
		int items = 0;
		Map<Place, Double> byPlace = new EnumMap<>(Place.class);
		for (Held h : all) {
			Option best = h.best();
			if (best == null) continue;
			items++;
			total += best.net();
			byPlace.merge(best.place(), best.net(), Double::sum);
		}
		int h = 26 + STAT_H + 8;
		Ui.box(g, x, y, w, h, 5, 0xFF14223A, Ui.TILE_ACTIVE_BORDER);
		Ui.draw(g, font, Lang.t("Wenn du alles jetzt verkaufst", "If you sell everything now"), Ui.SEMIBOLD, x + 8, y + 8, Ui.TEXT);
		int sy = y + 26, gap = 6, fw = (w - 16 - gap * 3) / 4;
		statBox(g, x + 8, sy, fw, Lang.t("Gesamtwert", "Total value"), Format.fixedShort(total), items + Lang.t(" Items, alle Slayer", " items, all slayers"), GOLD);
		statBox(g, x + 8 + (fw + gap), sy, fw, "Bazaar", Format.fixedShort(byPlace.getOrDefault(Place.BAZAAR_INSTANT, 0.0)
				+ byPlace.getOrDefault(Place.BAZAAR_OFFER, 0.0)), Lang.t("Sofort + Angebot", "instant + offer"), Ui.TEXT);
		statBox(g, x + 8 + (fw + gap) * 2, sy, fw, Lang.t("Auktionshaus", "Auction house"), Format.fixedShort(byPlace.getOrDefault(Place.AUCTION, 0.0)),
				"BIN", Ui.TEXT);
		statBox(g, x + 8 + (fw + gap) * 3, sy, fw, "NPC", Format.fixedShort(byPlace.getOrDefault(Place.NPC, 0.0)),
				Lang.t("Händler", "merchant"), Ui.TEXT);
		return y + h;
	}

	private String tooltipFor(Held h) {
		StringBuilder sb = new StringBuilder(h.amount() + "x " + h.name());
		if (h.options().isEmpty()) {
			sb.append("\n").append(Lang.t("Gerade kein Verkaufsweg mit Preis bekannt", "No selling option with a price known right now"));
		}
		for (int i = 0; i < h.options().size(); i++) {
			Option o = h.options().get(i);
			sb.append("\n").append(i == 0 ? "» " : "   ").append(o.place().displayName()).append(": ").append(Format.fixedShort(o.net()));
			if (o.gross() != o.net()) sb.append(Lang.t(" (vor Steuern ", " (before taxes ")).append(Format.fixedShort(o.gross())).append(")");
		}
		if (h.soulbound()) sb.append("\n").append(Lang.t("Soulbound: nur an den NPC", "Soulbound: NPC only"));
		return sb.toString();
	}

	private static String shortPlace(Place p) {
		return switch (p) {
			case BAZAAR_INSTANT -> Lang.t("Bazaar sofort", "Bazaar instant");
			case BAZAAR_OFFER -> Lang.t("Bazaar Angebot", "Bazaar offer");
			case AUCTION -> Lang.t("Auktionshaus", "Auction house");
			case NPC -> "NPC";
		};
	}

	private void right(GuiGraphicsExtractor g, String s, int rightX, int y, int color) {
		Ui.draw(g, font, s, Ui.SMALL, rightX - Ui.width(font, s, Ui.SMALL), y, color);
	}
}
