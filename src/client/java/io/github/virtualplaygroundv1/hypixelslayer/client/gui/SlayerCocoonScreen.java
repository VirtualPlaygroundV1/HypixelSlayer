package io.github.virtualplaygroundv1.hypixelslayer.client.gui;

import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;
import io.github.virtualplaygroundv1.hypixelslayer.client.gui.SlayerHistoryScreen.SlayerEntry;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.Format;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SlayerProfitTracker;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.CocoonStats;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.RngMeter;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SlayerTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

import java.util.List;
import java.util.Map;

/** Cocoon-Bilanz (/slayer cocoons): wie oft der Primordial Belt ausgelöst hat und was das an Coins und Zeit gespart hat. */
public class SlayerCocoonScreen extends SlayerPageScreen {
	private static final int VIOLET = 0xFFC77DFF;
	private String confirmReset = null;
	private long confirmUntil = 0;

	public SlayerCocoonScreen(Screen parent) {
		super(parent);
	}

	@Override
	protected String title() {
		return Lang.t("Cocoon-Bilanz", "Cocoon Balance");
	}

	@Override
	protected String hint() {
		return Lang.t("Was dir der Primordial Belt spart", "What the Primordial Belt saves you");
	}

	@Override
	protected String sidebarInfo(SlayerEntry e) {
		return Format.separators(CocoonStats.totalCocoons(e.type())) + " Cocoons";
	}

	@Override
	protected int content(GuiGraphicsExtractor g, int x, int y, int w, int mx, int my) {
		if (confirmReset != null && System.currentTimeMillis() > confirmUntil) confirmReset = null;
		List<Map.Entry<String, CocoonStats.Stats>> tiers = CocoonStats.forType(selected.type());
		if (tiers.isEmpty()) {
			Ui.draw(g, font, Lang.t("Noch keine Daten.", "No data yet."), Ui.REGULAR, x + 2, y, Ui.TEXT_MUTED);
			Ui.draw(g, font, Lang.t("Ab jetzt wird jeder Boss und jeder Cocoon gezählt.",
					"From now on every boss and every cocoon is counted."), Ui.SMALL, x + 2, y + 13, Ui.TEXT_DIM);
			return y + 30;
		}
		y = totalCard(g, tiers, x, y, w) + 6;
		for (Map.Entry<String, CocoonStats.Stats> e : tiers) y = card(g, e.getKey(), e.getValue(), x, y, w, mx, my) + 6;
		return y;
	}

	/** Gesamt über alle Tiers dieses Slayers, dazu die Summe über alle Slayer. */
	private int totalCard(GuiGraphicsExtractor g, List<Map.Entry<String, CocoonStats.Stats>> tiers, int x, int y, int w) {
		long bosses = 0, cocoons = 0, coins = 0;
		double seconds = 0;
		for (Map.Entry<String, CocoonStats.Stats> e : tiers) {
			CocoonStats.Stats s = e.getValue();
			bosses += s.bosses;
			cocoons += s.cocoons;
			coins += s.savedCoins;
			if (s.savedSeconds() > 0) seconds += s.savedSeconds();
		}
		long allCoins = 0;
		for (SlayerEntry e : SlayerHistoryScreen.SLAYERS) {
			for (Map.Entry<String, CocoonStats.Stats> t : CocoonStats.forType(e.type())) allCoins += t.getValue().savedCoins;
		}
		int h = 26 + STAT_H + 30;
		Ui.box(g, x, y, w, h, 5, 0xFF14223A, Ui.TILE_ACTIVE_BORDER);
		Ui.draw(g, font, Lang.t("Insgesamt gespart", "Total saved"), Ui.SEMIBOLD, x + 8, y + 8, Ui.TEXT);
		Ui.draw(g, font, Lang.t("alle Tiers", "all tiers"), Ui.SMALL,
				x + 14 + Ui.width(font, Lang.t("Insgesamt gespart", "Total saved"), Ui.SEMIBOLD), y + 9, Ui.TEXT_MUTED);
		int sy = y + 26, gap = 6, fw = (w - 16 - gap * 3) / 4;
		statBox(g, x + 8, sy, fw, Lang.t("Gespart: Coins", "Saved: coins"), Format.fixedShort(coins),
				Format.separators(coins) + " Coins", GOLD);
		statBox(g, x + 8 + (fw + gap), sy, fw, Lang.t("Gespart: Zeit", "Saved: time"),
				seconds > 0 ? RngMeter.hoursMinutes(seconds) : "–", Lang.t("ohne Mob-Phasen", "no mob phases"), GREEN);
		statBox(g, x + 8 + (fw + gap) * 2, sy, fw, "Cocoons", Format.separators(cocoons),
				Lang.t("von ", "of ") + Format.separators(bosses) + Lang.t(" Bossen", " bosses"), VIOLET);
		statBox(g, x + 8 + (fw + gap) * 3, sy, fw, Lang.t("Cocoon-Rate", "Cocoon rate"),
				String.format(Format.locale(), "%.1f %%", bosses > 0 ? cocoons * 100.0 / bosses : 0), Lang.t("alle Tiers", "all tiers"), Ui.TEXT);
		Ui.drawClipped(g, font, Lang.t("Alle Slayer zusammen: ", "All slayers combined: ") + Format.separators(allCoins)
				+ Lang.t(" Coins gespart", " coins saved"), Ui.SMALL, x + 8, y + h - 16, Ui.TEXT_MUTED, w - 16);
		return y + h;
	}

	private int card(GuiGraphicsExtractor g, String category, CocoonStats.Stats s, int x, int y, int w, int mx, int my) {
		int h = 26 + STAT_H + 30;
		Ui.box(g, x, y, w, h, 5, Ui.TILE, Ui.TILE_BORDER);
		String tier = "Tier " + category.substring(category.lastIndexOf(' ') + 1);
		Ui.draw(g, font, tier, Ui.SEMIBOLD, x + 8, y + 8, Ui.TEXT);
		Ui.draw(g, font, Format.separators(s.bosses) + Lang.t(" Bosse", " bosses"), Ui.SMALL,
				x + 14 + Ui.width(font, tier, Ui.SEMIBOLD), y + 9, Ui.TEXT_MUTED);
		resetButton(g, category, x + w - 8, y + 6, mx, my);

		int sy = y + 26, gap = 6, fw = (w - 16 - gap * 3) / 4;
		statBox(g, x + 8, sy, fw, "Cocoons", Format.separators(s.cocoons), Lang.t("ausgelöst", "triggered"), VIOLET);
		statBox(g, x + 8 + (fw + gap), sy, fw, Lang.t("Cocoon-Rate", "Cocoon rate"),
				String.format(Format.locale(), "%.1f %%", s.rate() * 100),
				s.cocoons > 0 ? everyNth(Math.round(s.bosses / (double) s.cocoons))
						: "–", Ui.TEXT);
		long perQuest = s.cocoons - s.unpricedCocoons > 0 ? s.savedCoins / (s.cocoons - s.unpricedCocoons) : 0;
		statBox(g, x + 8 + (fw + gap) * 2, sy, fw, Lang.t("Gespart: Coins", "Saved: coins"), Format.fixedShort(s.savedCoins),
				perQuest > 0 ? (s.cocoons - s.unpricedCocoons) + " × " + Format.fixedShort(perQuest) : "–", GOLD);
		double sec = s.savedSeconds();
		statBox(g, x + 8 + (fw + gap) * 3, sy, fw, Lang.t("Gespart: Zeit", "Saved: time"),
				sec > 0 ? RngMeter.hoursMinutes(sec) : "–", Lang.t("ohne Mob-Phase", "no mob phase"), GREEN);

		// Fußzeile: Grundlage der Rechnung
		long cost = SlayerProfitTracker.exactCost(category);
		double mob = s.averageMobPhase();
		String basis = Lang.t("Spawn-Kosten pro Quest: ", "Spawn cost per quest: ") + (cost > 0 ? Format.fixedShort(cost) : "–")
				+ "  ·  " + Lang.t("Ø Mob-Phase: ", "Ø mob phase: ") + (mob > 0 ? SlayerTracker.seconds(mob) : "–");
		if (s.unpricedCocoons > 0) basis += "  ·  " + s.unpricedCocoons + Lang.t(" ohne bekannten Preis", " without known price");
		Ui.drawClipped(g, font, basis, Ui.SMALL, x + 8, y + h - 16, Ui.TEXT_DIM, w - 16);
		return y + h;
	}

	private void resetButton(GuiGraphicsExtractor g, String category, int right, int y, int mx, int my) {
		boolean confirming = category.equals(confirmReset);
		String label = confirming ? Lang.t("Wirklich löschen?", "Really delete?") : Lang.t("Zurücksetzen", "Reset");
		int rw = Ui.width(font, label, Ui.SMALL) + 12;
		int rx = right - rw;
		boolean hover = hovered(mx, my, rx, y, rw, 15);
		Ui.box(g, rx, y, rw, 15, 4, confirming ? 0xFF3A1418 : (hover ? Ui.TILE_HOVER : 0xFF151A22),
				confirming ? 0xFFB33A48 : (hover ? Ui.TILE_BORDER_HOVER : Ui.TILE_BORDER));
		Ui.drawCentered(g, font, label, Ui.SMALL, rx + rw / 2, y + 4, confirming ? 0xFFFF8A96 : Ui.TEXT_MUTED, false);
		if (hover) addHotspot(g, rx, y, rw, 15, mx, my, () -> {
			if (category.equals(confirmReset) && System.currentTimeMillis() > confirmUntil - 3500) {
				CocoonStats.reset(category);
				confirmReset = null;
			} else {
				confirmReset = category;
				confirmUntil = System.currentTimeMillis() + 4000;
			}
		});
	}

	/** "jeder 5. Boss" bzw. "every 5th boss" (englische Ordnungszahl: 1st, 2nd, 3rd, 4th, 11th–13th). */
	private static String everyNth(long n) {
		if (n <= 1) return Lang.t("jeder Boss", "every boss");
		String suffix = (n % 100 >= 11 && n % 100 <= 13) ? "th"
				: switch ((int) (n % 10)) { case 1 -> "st"; case 2 -> "nd"; case 3 -> "rd"; default -> "th"; };
		return Lang.t("jeder " + Format.separators(n) + ". Boss", "every " + Format.separators(n) + suffix + " boss");
	}
}
