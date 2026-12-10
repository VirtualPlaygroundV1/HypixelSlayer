package io.github.virtualplaygroundv1.hypixelslayer.client.gui;

import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;
import io.github.virtualplaygroundv1.hypixelslayer.client.gui.SlayerHistoryScreen.SlayerEntry;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.Format;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.RngMeter;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SlayerLevels;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SlayerLevels.Plan;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SlayerLevels.Slayer;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SlayerLevels.State;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SlayerTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

/**
 * Slayer-Level-Prognose (/slayer level): links Level bzw. fehlende XP pro Slayer, rechts oben die Übersicht bis zum
 * nächsten Level, darunter die Werte pro Tier und ein Level-Guide (XP und Bosse pro Level und Tier).
 */
public class SlayerLevelScreen extends SlayerPageScreen {
	private static final int ROW = 12;
	private static final int BAR_TRACK = 0xC01A202A;

	public SlayerLevelScreen(Screen parent) {
		super(parent);
	}

	@Override
	protected String title() {
		return Lang.t("Level-Prognose", "Level Forecast");
	}

	@Override
	protected String hint() {
		return Lang.t("Bosse, Kosten und Zeit bis zum Level-Up", "Bosses, costs and time until level up");
	}

	@Override
	protected String sidebarInfo(SlayerEntry e) {
		Slayer s = SlayerLevels.byType(e.type());
		if (s == null) return "";
		State st = SlayerLevels.state(s.type());
		if (st.level < 0) return Lang.t("Level unbekannt", "Level unknown");
		if (st.maxed(s)) return "LVL " + st.level + " · MAX";
		if (st.xpToNext > 0) return "LVL " + st.level + " · " + Format.fixedShort(st.xpToNext) + Lang.t(" fehlen", " left");
		return "LVL " + st.level;
	}

	@Override
	protected int content(GuiGraphicsExtractor g, int x, int y, int w, int mx, int my) {
		Slayer s = SlayerLevels.byType(selected.type());
		if (s == null) return y;
		State st = SlayerLevels.state(s.type());
		int tier = SlayerLevels.overviewTier(s);
		y = overview(g, s, st, tier, x, y, w) + 8;
		y = tierTable(g, s, x, y, w, mx, my) + 10;
		y = levelGuide(g, s, st, x, y, w, mx, my);
		return y + 4;
	}

	// ------------------------------------------------------------------ Übersicht

	private int overview(GuiGraphicsExtractor g, Slayer s, State st, int tier, int x, int y, int w) {
		boolean known = st.level >= 0;
		boolean maxed = known && st.maxed(s);
		int h = 26 + 10 + STAT_H + (maxed || !known ? 8 : 24);
		Ui.box(g, x, y, w, h, 5, 0xFF14223A, Ui.TILE_ACTIVE_BORDER);

		String title = !known ? Lang.t("Slayer-Level unbekannt", "Slayer level unknown")
				: maxed ? "Slayer-Level " + st.level + " (MAX)" : "Slayer-Level " + st.level + " → " + (st.level + 1);
		Ui.draw(g, font, title, Ui.SEMIBOLD, x + 8, y + 8, Ui.TEXT);
		String tierLabel = Lang.t("Rechnung mit Tier ", "Calculated with tier ") + SlayerLevels.roman(tier);
		Ui.draw(g, font, tierLabel, Ui.SMALL, x + w - 8 - Ui.width(font, tierLabel, Ui.SMALL), y + 9, Ui.TEXT_MUTED);

		// Fortschrittsbalken zum nächsten Level
		int barY = y + 22;
		Ui.fillRounded(g, x + 8, barY, w - 16, 4, 2, BAR_TRACK);
		if (known) {
			double frac = 1;
			if (!maxed) {
				long from = s.xpFor(st.level), to = s.xpFor(st.level + 1);
				long total = st.totalXp(s);
				frac = st.xpToNext >= 0 && to > from ? Math.max(0, Math.min(1, (total - from) / (double) (to - from))) : 0;
			}
			int filled = (int) Math.round((w - 16) * frac);
			if (filled > 0) Ui.fillRounded(g, x + 8, barY, filled, 4, 2, maxed ? GREEN : Ui.CYAN);
		}

		int sy = y + 36, gap = 6, fw = (w - 16 - gap * 3) / 4;
		String category = SlayerLevels.category(s, tier);
		if (!known) {
			Ui.draw(g, font, Lang.t("Öffne bei Maddox das Slayer-Menü oder schließe eine Quest ab,",
					"Open the slayer menu at Maddox or finish a quest"), Ui.SMALL, x + 8, sy + 2, Ui.TEXT_MUTED);
			Ui.draw(g, font, Lang.t("dann kennt die Mod dein Level.", "so the mod knows your level."), Ui.SMALL, x + 8, sy + 13, Ui.TEXT_MUTED);
			Ui.draw(g, font, Lang.t("Der Level-Guide unten gilt trotzdem.", "The level guide below works anyway."), Ui.SMALL, x + 8, sy + 24, Ui.TEXT_DIM);
		} else if (maxed) {
			boolean[] measured = {false};
			long per = SlayerLevels.xpPerBoss(s, category, measured);
			double sec = SlayerLevels.secondsPerBoss(category);
			statBox(g, x + 8, sy, fw, "Level", st.level + " (MAX)", Lang.t("erreicht", "reached"), GREEN);
			statBox(g, x + 8 + (fw + gap), sy, fw, Lang.t("Gesamt-XP", "Total XP"), Format.fixedShort(s.xpFor(s.maxLevel())) + "+",
					Lang.t("für Max-Level", "for max level"), Ui.TEXT);
			statBox(g, x + 8 + (fw + gap) * 2, sy, fw, Lang.t("XP pro Boss", "XP per boss"), per > 0 ? Format.separators(per) : "–",
					"Tier " + SlayerLevels.roman(tier) + (measured[0] ? Lang.t(" · gemessen", " · measured") : Lang.t(" · Grundwert", " · base")), Ui.TEXT);
			statBox(g, x + 8 + (fw + gap) * 3, sy, fw, Lang.t("XP pro Stunde", "XP per hour"),
					per > 0 && sec > 0 ? Format.fixedShort(per * 3600 / sec) : "–", Lang.t("aus Profit-Tracker", "from profit tracker"), GOLD);
		} else {
			long xp = st.xpToNext >= 0 ? st.xpToNext : s.xpFor(st.level + 1) - s.xpFor(st.level);
			Plan p = SlayerLevels.plan(s, category, xp);
			statBox(g, x + 8, sy, fw, Lang.t("Noch XP", "XP left"), Format.separators(xp),
					st.xpToNext >= 0 ? Lang.t("bis LVL ", "until LVL ") + (st.level + 1) : Lang.t("ganzes Level (Rest unbekannt)", "full level (rest unknown)"), Ui.TEXT);
			statBox(g, x + 8 + (fw + gap), sy, fw, Lang.t("Bosse bis Level-Up", "Bosses to level up"),
					p.bosses() >= 0 ? Format.separators(p.bosses()) : "–",
					p.xpPerBoss() > 0 ? Format.separators(p.xpPerBoss()) + Lang.t(" XP/Boss", " XP/boss") + (p.measured() ? "" : io.github.virtualplaygroundv1.hypixelslayer.client.slayer.MayorInfo.slayerXpBuff() ? Lang.t(" (Grund + Aatrox)", " (base + Aatrox)") : Lang.t(" (Grund)", " (base)")) : "", Ui.CYAN);
			long cost = SlayerLevels.spawnCost(s, tier);
			statBox(g, x + 8 + (fw + gap) * 2, sy, fw, Lang.t("Spawn-Kosten", "Spawn costs"), p.cost() >= 0 ? Format.fixedShort(p.cost()) : "–",
					cost > 0 ? Format.fixedShort(cost) + Lang.t(" pro Boss", " per boss") : Lang.t("Tier einmal starten", "start tier once"), GOLD);
			double sec = SlayerLevels.secondsPerBoss(category);
			statBox(g, x + 8 + (fw + gap) * 3, sy, fw, Lang.t("Zeit bis Level-Up", "Time to level up"),
					p.seconds() > 0 ? RngMeter.hoursMinutes(p.seconds()) : "–",
					sec > 0 ? "Ø " + SlayerTracker.seconds(sec) + Lang.t(" pro Boss", " per boss") : Lang.t("noch keine Daten", "no data yet"), GREEN);

			// Bis zum Max-Level
			long toMax = s.xpFor(s.maxLevel()) - st.totalXp(s);
			Plan pm = SlayerLevels.plan(s, category, toMax);
			String line = Lang.t("Bis Max-Level (LVL ", "Until max level (LVL ") + s.maxLevel() + "): " + Format.separators(toMax) + " XP"
					+ (pm.bosses() > 0 ? " · " + Format.separators(pm.bosses()) + Lang.t(" Bosse", " bosses") : "")
					+ (pm.seconds() > 0 ? " · ≈ " + RngMeter.hoursMinutes(pm.seconds()) : "")
					+ (pm.cost() > 0 ? " · " + Format.fixedShort(pm.cost()) + " Coins" : "");
			Ui.drawClipped(g, font, line, Ui.SMALL, x + 8, y + h - 16, Ui.TEXT_MUTED, w - 16);
		}
		return y + h;
	}

	// ------------------------------------------------------------------ Werte pro Tier

	private int tierTable(GuiGraphicsExtractor g, Slayer s, int x, int y, int w, int mx, int my) {
		Ui.draw(g, font, Lang.t("Pro Boss nach Tier", "Per boss by tier"), Ui.SEMIBOLD, x + 2, y, Ui.CYAN);
		y += 13;
		int[] col = {x + 4, x + w * 30 / 100, x + w * 48 / 100, x + w * 66 / 100, x + w * 83 / 100, x + w - 4};
		Ui.draw(g, font, "Tier", Ui.SMALL, col[0], y, Ui.TEXT_MUTED);
		right(g, Lang.t("Grund-XP", "Base XP"), col[1], y, Ui.TEXT_MUTED);
		right(g, Lang.t("Deine XP", "Your XP"), col[2], y, Ui.TEXT_MUTED);
		right(g, Lang.t("Kosten", "Cost"), col[3], y, Ui.TEXT_MUTED);
		right(g, Lang.t("Zeit/Boss", "Time/boss"), col[4], y, Ui.TEXT_MUTED);
		right(g, Lang.t("XP/Stunde", "XP/hour"), col[5], y, Ui.TEXT_MUTED);
		y += 11;
		g.fill(x, y, x + w, y + 1, Ui.PANEL_BORDER);
		y += 3;
		for (int t = 1; t <= s.maxTier(); t++) {
			String category = SlayerLevels.category(s, t);
			boolean[] measured = {false};
			long per = SlayerLevels.xpPerBoss(s, category, measured);
			long cost = SlayerLevels.spawnCost(s, t);
			double sec = SlayerLevels.secondsPerBoss(category);
			if (hovered(mx, my, x, y - 1, w, ROW)) {
				Ui.fillRounded(g, x, y - 2, w, ROW, 2, 0xFF161B23);
				tooltip = category + "\n" + Lang.t("Grund-XP: ", "Base XP: ") + s.bossXp()[t - 1]
						+ (measured[0] ? "\n" + Lang.t("Deine gemessene XP: ", "Your measured XP: ") + Format.separators(per) : "")
						+ (cost > 0 ? "\n" + Lang.t("Kosten pro XP: ", "Cost per XP: ") + String.format(Format.locale(), "%.1f", cost / (double) per) + " Coins" : "");
			}
			Ui.draw(g, font, "Tier " + SlayerLevels.roman(t), Ui.SMALL, col[0], y, Ui.TEXT);
			right(g, Format.separators(s.bossXp()[t - 1]), col[1], y, Ui.TEXT_MUTED);
			right(g, measured[0] ? Format.separators(per) : "–", col[2], y, measured[0] ? Ui.TEXT : Ui.TEXT_DIM);
			right(g, cost > 0 ? Format.fixedShort(cost) : "–", col[3], y, cost > 0 ? GOLD : Ui.TEXT_DIM);
			right(g, sec > 0 ? SlayerTracker.seconds(sec) : "–", col[4], y, sec > 0 ? Ui.TEXT : Ui.TEXT_DIM);
			right(g, sec > 0 && per > 0 ? Format.fixedShort(per * 3600 / sec) : "–", col[5], y, sec > 0 ? GREEN : Ui.TEXT_DIM);
			y += ROW;
		}
		return y;
	}

	// ------------------------------------------------------------------ Level-Guide

	private int levelGuide(GuiGraphicsExtractor g, Slayer s, State st, int x, int y, int w, int mx, int my) {
		Ui.draw(g, font, Lang.t("Level-Guide: Bosse pro Level", "Level guide: bosses per level"), Ui.SEMIBOLD, x + 2, y, Ui.CYAN);
		y += 13;
		int tiers = s.maxTier();
		int[] col = new int[3 + tiers];
		col[0] = x + 4;
		col[1] = x + w * 30 / 100;
		col[2] = x + w * 47 / 100;
		int tierStart = x + w * 47 / 100, tierW = (x + w - 4 - tierStart) / tiers;
		for (int t = 1; t <= tiers; t++) col[2 + t] = tierStart + tierW * t;

		Ui.draw(g, font, "Level", Ui.SMALL, col[0], y, Ui.TEXT_MUTED);
		right(g, Lang.t("XP gesamt", "Total XP"), col[1], y, Ui.TEXT_MUTED);
		right(g, Lang.t("XP Level", "Level XP"), col[2], y, Ui.TEXT_MUTED);
		for (int t = 1; t <= tiers; t++) right(g, "T" + SlayerLevels.roman(t), col[2 + t], y, Ui.TEXT_MUTED);
		y += 11;
		g.fill(x, y, x + w, y + 1, Ui.PANEL_BORDER);
		y += 3;

		for (int lvl = 1; lvl <= s.maxLevel(); lvl++) {
			long total = s.xpFor(lvl);
			long step = total - s.xpFor(lvl - 1);
			boolean reached = st.level >= lvl;
			boolean next = st.level >= 0 && lvl == st.level + 1;
			if (next) Ui.fillRounded(g, x, y - 2, w, ROW, 2, 0xFF14223A);
			if (hovered(mx, my, x, y - 1, w, ROW)) {
				if (!next) Ui.fillRounded(g, x, y - 2, w, ROW, 2, 0xFF161B23);
				tooltip = guideTooltip(s, lvl, step, total);
			}
			int color = next ? Ui.TEXT : reached ? Ui.TEXT_DIM : Ui.TEXT_MUTED;
			Ui.draw(g, font, "LVL " + lvl + (reached ? Lang.t("  erreicht", "  reached") : next ? Lang.t("  nächstes", "  next") : ""),
					Ui.SMALL, col[0], y, next ? Ui.CYAN : reached ? GREEN : Ui.TEXT_MUTED);
			right(g, Format.separators(total), col[1], y, color);
			right(g, Format.separators(step), col[2], y, color);
			for (int t = 1; t <= tiers; t++) {
				long per = s.bossXp()[t - 1];
				right(g, Format.separators((long) Math.ceil(step / (double) per)), col[2 + t], y, color);
			}
			y += ROW;
		}
		y += 4;
		for (String line : Ui.wrap(font, Lang.t(
				"Bosse mit Grund-XP ohne Boni, jeweils vom vorherigen Level aus. Mit Boni wie dem Aatrox-Perk brauchst du weniger. "
						+ "Fahr über eine Zeile für Zeit und Kosten mit deinen Werten und die Bosse ab Level 0.",
				"Bosses with base XP without boosts, each from the previous level. With boosts like the Aatrox perk you need fewer. "
						+ "Hover a row for time and costs with your numbers and the bosses from level 0."), Ui.SMALL, w)) {
			Ui.draw(g, font, line, Ui.SMALL, x, y, Ui.TEXT_DIM);
			y += 10;
		}
		return y;
	}

	private String guideTooltip(Slayer s, int lvl, long step, long total) {
		StringBuilder sb = new StringBuilder("LVL " + lvl + ": " + Format.separators(step) + " XP ("
				+ Format.separators(total) + Lang.t(" gesamt)", " total)"));
		for (int t = 1; t <= s.maxTier(); t++) {
			String category = SlayerLevels.category(s, t);
			long base = s.bossXp()[t - 1];
			long bosses = (long) Math.ceil(step / (double) base);
			long fromZero = (long) Math.ceil(total / (double) base);
			long cost = SlayerLevels.spawnCost(s, t);
			double sec = SlayerLevels.secondsPerBoss(category);
			sb.append("\nTier ").append(SlayerLevels.roman(t)).append(": ").append(Format.separators(bosses)).append(Lang.t(" Bosse", " bosses"));
			if (sec > 0) sb.append(" · ≈ ").append(RngMeter.hoursMinutes(sec * bosses));
			if (cost > 0) sb.append(" · ").append(Format.fixedShort(cost * (double) bosses));
			sb.append(Lang.t(" (ab LVL 0: ", " (from LVL 0: ")).append(Format.separators(fromZero)).append(")");
		}
		return sb.toString();
	}

	private void right(GuiGraphicsExtractor g, String s, int rightX, int y, int color) {
		Ui.draw(g, font, s, Ui.SMALL, rightX - Ui.width(font, s, Ui.SMALL), y, color);
	}
}
