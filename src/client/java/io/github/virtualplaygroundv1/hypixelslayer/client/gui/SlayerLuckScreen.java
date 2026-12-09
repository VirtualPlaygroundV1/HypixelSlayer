package io.github.virtualplaygroundv1.hypixelslayer.client.gui;

import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;
import io.github.virtualplaygroundv1.hypixelslayer.client.gui.SlayerHistoryScreen.SlayerEntry;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.Format;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.LuckStats;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.RngMeter;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

import java.math.BigDecimal;
import java.util.List;

/** Glücks-Meter (/slayer luck): erwartete gegen tatsächliche Drops und Pechsträhnen pro Item. */
public class SlayerLuckScreen extends SlayerPageScreen {
	private static final int ROW = 12;
	private boolean confirmReset = false;
	private long confirmUntil = 0;

	public SlayerLuckScreen(Screen parent) {
		super(parent);
	}

	@Override
	protected String title() {
		return Lang.t("Glücks-Meter", "Luck Meter");
	}

	@Override
	protected String hint() {
		return Lang.t("Erwartete gegen echte Drops", "Expected vs. actual drops");
	}

	@Override
	protected String sidebarInfo(SlayerEntry e) {
		LuckStats.TypeLuck t = LuckStats.get(e.type());
		return Format.separators(t != null ? t.totalBosses() : 0) + Lang.t(" Bosse", " bosses");
	}

	@Override
	protected int content(GuiGraphicsExtractor g, int x, int y, int w, int mx, int my) {
		if (confirmReset && System.currentTimeMillis() > confirmUntil) confirmReset = false;
		String type = selected.type();
		RngMeter.Meter meter = RngMeter.meter(type);
		if (meter == null || meter.drops.isEmpty()) {
			Ui.draw(g, font, Lang.t("Drop-Chancen noch unbekannt.", "Drop chances not known yet."), Ui.REGULAR, x + 2, y, Ui.TEXT_MUTED);
			Ui.draw(g, font, Lang.t("Öffne einmal das RNG-Meter dieses Slayers bei Maddox.",
					"Open this slayer's RNG meter at Maddox once."), Ui.SMALL, x + 2, y + 13, Ui.TEXT_DIM);
			return y + 30;
		}
		LuckStats.TypeLuck t = LuckStats.get(type);
		List<LuckStats.Result> results = LuckStats.results(type);

		// ---------- Übersicht
		double sumExpected = 0;
		long sumDrops = 0, sumMeter = 0;
		for (LuckStats.Result r : results) {
			sumExpected += r.expected();
			sumDrops += r.drops();
			sumMeter += r.meterDrops();
		}
		int h = 26 + STAT_H + 8;
		Ui.box(g, x, y, w, h, 5, Ui.TILE, Ui.TILE_BORDER);
		Ui.draw(g, font, Lang.t("Übersicht", "Overview"), Ui.SEMIBOLD, x + 8, y + 8, Ui.TEXT);
		String since = t != null ? Lang.t("seit ", "since ") + java.time.Instant.ofEpochMilli(t.since).atZone(java.time.ZoneId.systemDefault())
				.format(java.time.format.DateTimeFormatter.ofPattern(Lang.german() ? "dd.MM.yyyy" : "MM/dd/yyyy")) : "";
		Ui.draw(g, font, since, Ui.SMALL, x + 14 + Ui.width(font, Lang.t("Übersicht", "Overview"), Ui.SEMIBOLD), y + 9, Ui.TEXT_MUTED);
		resetButton(g, type, x + w - 8, y + 6, mx, my);

		int sy = y + 26, gap = 6, fw = (w - 16 - gap * 3) / 4;
		statBox(g, x + 8, sy, fw, Lang.t("Bosse", "Bosses"), Format.separators(t != null ? t.totalBosses() : 0),
				Lang.t("gezählt", "counted"), Ui.TEXT);
		statBox(g, x + 8 + (fw + gap), sy, fw, Lang.t("Seltene Drops", "Rare drops"), Format.separators(sumDrops),
				sumMeter > 0 ? "+" + sumMeter + Lang.t(" vom RNG-Meter", " from RNG meter") : Lang.t("durch Glück", "by luck"), GOLD);
		statBox(g, x + 8 + (fw + gap) * 2, sy, fw, Lang.t("Erwartet", "Expected"), decimal(sumExpected),
				t != null && t.magicFind > 0 ? Lang.t("inkl. Magic Find", "incl. Magic Find") : Lang.t("ohne Magic Find", "no Magic Find"), Ui.TEXT);
		double luck = sumExpected > 0 ? (sumDrops / sumExpected - 1) * 100 : Double.NaN;
		statBox(g, x + 8 + (fw + gap) * 3, sy, fw, Lang.t("Glück", "Luck"), percent(luck),
				Double.isNaN(luck) ? "–" : luck >= 0 ? Lang.t("über dem Schnitt", "above average") : Lang.t("unter dem Schnitt", "below average"),
				luckColor(luck));
		y += h + 8;

		// ---------- Tabelle pro Item
		int[] col = columns(x, w);
		y = infoCard(g, results, x, y, w, mx, my) + 8;

		Ui.draw(g, font, "Item", Ui.SMALL, col[0], y, Ui.TEXT_MUTED);
		header(g, Lang.t("Chance", "Chance"), col[1], y, mx, my, Lang.t(
				"Grund-Chance pro Boss laut RNG-Meter-Menü\n(ohne Magic Find)", "Base chance per boss from the RNG meter menu\n(without Magic Find)"));
		header(g, "Drops", col[2], y, mx, my, Lang.t(
				"Deine Drops durch Glück\n\"+1\" = zusätzlich vom RNG-Meter garantiert", "Your drops by luck\n\"+1\" = additionally guaranteed by the RNG meter"));
		header(g, Lang.t("Erwartet", "Expected"), col[3], y, mx, my, Lang.t(
				"So viele Drops wären bei deiner Anzahl Bosse\nim Durchschnitt zu erwarten", "This many drops would be expected on average\nfor your number of bosses"));
		header(g, Lang.t("Glück", "Luck"), col[4], y, mx, my, Lang.t(
				"Drops ÷ Erwartet − 1\n+100 % = doppelt so viele wie im Schnitt\n−50 % = halb so viele", "Drops ÷ expected − 1\n+100 % = twice as many as average\n−50 % = half as many"));
		header(g, Lang.t("Seit Drop", "Since drop"), col[5], y, mx, my, Lang.t(
				"Bosse seit dem letzten Drop\nGelb/Rot: nur noch 30 % / 10 % aller Spieler\nhätten so lange gewartet",
				"Bosses since the last drop\nYellow/red: only 30 % / 10 % of all players\nwould have waited this long"));
		y += 11;
		g.fill(x, y, x + w, y + 1, Ui.PANEL_BORDER);
		y += 3;
		for (LuckStats.Result r : results) {
			boolean hover = hovered(mx, my, x, y - 1, w, ROW);
			if (hover) {
				Ui.fillRounded(g, x, y - 2, w, ROW, 2, 0xFF161B23);
				double per = r.bossesPerDrop(r.mfFactor());
				tooltip = r.name() + "\n"
						+ Lang.t("Ab Tier ", "From tier ") + r.minTier() + " · " + Format.separators(r.eligible()) + Lang.t(" passende Bosse", " eligible bosses") + "\n"
						+ (per > 0 ? Lang.t("Im Schnitt alle ", "On average every ") + Format.separators(Math.round(per)) + Lang.t(" Bosse", " bosses") + "\n" : "")
						+ Lang.t("So lange ohne Drop zu bleiben: ", "Chance to stay dry this long: ")
						+ String.format(Format.locale(), "%.1f %%", r.dryChance() * 100)
						+ (r.meterDrops() > 0 ? "\n" + r.meterDrops() + Lang.t("x vom RNG-Meter (zählt nicht als Glück)", "x from RNG meter (not counted as luck)") : "");
			}
			Ui.drawClipped(g, font, r.name(), Ui.SMALL, col[0], y, Ui.TEXT, col[1] - col[0] - 46);
			right(g, chance(r.chance()), col[1], y, Ui.TEXT_MUTED);
			right(g, r.drops() + (r.meterDrops() > 0 ? " +" + r.meterDrops() : ""), col[2], y, r.drops() > 0 ? GOLD : Ui.TEXT_MUTED);
			right(g, decimal(r.expected()), col[3], y, Ui.TEXT_MUTED);
			double l = r.luckPercent();
			right(g, r.expected() >= 0.05 ? percent(l) : "–", col[4], y, r.expected() >= 0.05 ? luckColor(l) : Ui.TEXT_DIM);
			// Pechsträhne rot, wenn nur noch wenige so lange gewartet hätten
			int dryColor = r.dryChance() < 0.1 ? RED : r.dryChance() < 0.3 ? GOLD : Ui.TEXT_MUTED;
			right(g, Format.separators(r.sinceLast()), col[5], y, dryColor);
			y += ROW;
		}
		return y + 6;
	}

	/** Spaltenüberschrift mit Erklärung beim Drüberfahren. */
	private void header(GuiGraphicsExtractor g, String s, int rightX, int y, int mx, int my, String help) {
		int w = Ui.width(font, s, Ui.SMALL);
		boolean hover = hovered(mx, my, rightX - w - 2, y - 2, w + 4, 11);
		Ui.draw(g, font, s, Ui.SMALL, rightX - w, y, hover ? Ui.TEXT : Ui.TEXT_MUTED);
		g.fill(rightX - w, y + 9, rightX, y + 10, hover ? Ui.CYAN : 0xFF3A4250);
		if (hover) tooltip = help;
	}

	// ------------------------------------------------------------------ Info-Kasten

	private static final String INFO_KEY = "luck_info_open";

	/** Aufklappbare Erklärung: was "Glück" bedeutet, wie gerechnet wird (mit echtem Beispiel) und worauf man achten sollte. */
	private int infoCard(GuiGraphicsExtractor g, List<LuckStats.Result> results, int x, int y, int w, int mx, int my) {
		boolean open = io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig.getNumber(INFO_KEY, 1) > 0;
		int tw = w - 20;

		// Inhalt als Zeilen: {Text, Stil-Kennung}; "h" = Zwischenüberschrift, "f" = Formel, "t" = Text
		List<String[]> blocks = new java.util.ArrayList<>();
		if (open) {
			blocks.add(new String[] {Lang.t("Was zeigt „Glück“?", "What does \"Luck\" show?"), "h"});
			blocks.add(new String[] {Lang.t(
					"Wie viel öfter oder seltener du ein Item bekommen hast, als es bei deiner Anzahl Bosse im Durchschnitt zu erwarten war. "
							+ "0 % = genau im Schnitt · +100 % = doppelt so viele · −50 % = halb so viele · −100 % = noch keiner, obwohl schon welche "
							+ "zu erwarten wären · „–“ = noch zu wenige Bosse für eine Aussage.",
					"How much more or less often you got an item than expected on average for your number of bosses. "
							+ "0 % = exactly average · +100 % = twice as many · −50 % = half as many · −100 % = none yet although some were "
							+ "expected · \"–\" = not enough bosses yet."), "t"});
			blocks.add(new String[] {Lang.t("So wird gerechnet", "How it is calculated"), "h"});
			blocks.add(new String[] {Lang.t("1. Chance pro Boss = Chance aus dem RNG-Meter × (1 + Magic Find ÷ 100)",
					"1. Chance per boss = chance from the RNG meter × (1 + Magic Find ÷ 100)"), "f"});
			blocks.add(new String[] {Lang.t("2. Erwartet = passende Bosse × Chance pro Boss", "2. Expected = eligible bosses × chance per boss"), "f"});
			blocks.add(new String[] {Lang.t("3. Glück = Drops ÷ Erwartet − 1", "3. Luck = drops ÷ expected − 1"), "f"});
			String example = example(results);
			if (example != null) {
				blocks.add(new String[] {Lang.t("Beispiel mit deinen Werten", "Example with your numbers"), "h"});
				blocks.add(new String[] {example, "t"});
			}
			blocks.add(new String[] {Lang.t("Gut zu wissen", "Good to know"), "h"});
			blocks.add(new String[] {Lang.t("• Ein Drop zählt einmal, egal wie viele Stück („3x Foul Flesh“ = 1 Drop).",
					"• A drop counts once, no matter how many items (\"3x Foul Flesh\" = 1 drop)."), "t"});
			blocks.add(new String[] {Lang.t("• Es zählen nur Bosse ab dem Mindest-Tier des Items.",
					"• Only bosses from the item's minimum tier count."), "t"});
			blocks.add(new String[] {Lang.t("• Drops vom RNG-Meter sind kein Glück: Sie stehen als „+1“ neben den Drops und beenden nur die Pechsträhne.",
					"• RNG meter drops are not luck: they show as \"+1\" next to the drops and only end the dry streak."), "t"});
			blocks.add(new String[] {Lang.t("• Am Anfang schwankt der Wert stark. Aussagekräftig wird er erst nach einigen hundert Bossen, bei sehr seltenen Items erst nach Tausenden.",
					"• The value fluctuates a lot at first. It becomes meaningful after a few hundred bosses, for very rare items only after thousands."), "t"});
			blocks.add(new String[] {Lang.t("• Der Bonus des RNG-Meters auf das gewählte Item ist nicht eingerechnet, dort ist das Glück etwas zu hoch.",
					"• The RNG meter's bonus on the selected item is not included, so luck is slightly too high for it."), "t"});
			blocks.add(new String[] {Lang.t("• Fahr mit der Maus über eine Spaltenüberschrift oder eine Zeile für mehr Details.",
					"• Hover a column header or a row for more details."), "t"});
		}

		// Höhe berechnen
		List<Object[]> lines = new java.util.ArrayList<>();
		for (String[] b : blocks) {
			Ui.TextStyle style = b[1].equals("h") ? Ui.SEMIBOLD : Ui.SMALL;
			int color = b[1].equals("h") ? Ui.CYAN : b[1].equals("f") ? Ui.TEXT : Ui.TEXT_MUTED;
			if (b[1].equals("h") && !lines.isEmpty()) lines.add(null); // Abstand vor Überschriften
			for (String l : Ui.wrap(font, b[0], style, tw - (b[1].equals("f") ? 8 : 0))) {
				lines.add(new Object[] {l, style, color, b[1].equals("f") ? 8 : 0});
			}
		}
		int contentH = 0;
		for (Object[] l : lines) contentH += l == null ? 4 : 10;
		int h = 20 + (open ? contentH + 6 : 0);
		boolean headHover = hovered(mx, my, x, y, w, 20);
		Ui.box(g, x, y, w, h, 5, 0xFF101722, headHover ? Ui.TILE_BORDER_HOVER : 0xFF24344C);
		Ui.draw(g, font, Lang.t("So funktioniert das Glücks-Meter", "How the luck meter works"), Ui.SEMIBOLD, x + 8, y + 6, Ui.CYAN);
		String toggle = open ? Lang.t("zuklappen", "collapse") : Lang.t("aufklappen", "expand");
		Ui.draw(g, font, toggle, Ui.SMALL, x + w - 8 - Ui.width(font, toggle, Ui.SMALL), y + 7, headHover ? Ui.TEXT : Ui.TEXT_MUTED);
		if (headHover) addHotspot(g, x, y, w, 20, mx, my, () -> {
			io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig.setNumber(INFO_KEY, open ? 0 : 1);
			io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig.save();
		});

		int ly = y + 22;
		for (Object[] l : lines) {
			if (l == null) {
				ly += 4;
				continue;
			}
			Ui.draw(g, font, (String) l[0], (Ui.TextStyle) l[1], x + 10 + (int) l[3], ly, (int) l[2]);
			ly += 10;
		}
		return y + h;
	}

	/** Rechenbeispiel mit einem Item, das schon gedroppt ist (sonst mit dem häufigsten Item). */
	private String example(List<LuckStats.Result> results) {
		LuckStats.Result pick = null;
		for (LuckStats.Result r : results) {
			if (r.drops() > 0 && r.expected() >= 0.05 && (pick == null || r.expected() > pick.expected())) pick = r;
		}
		if (pick == null) {
			for (LuckStats.Result r : results) if (r.eligible() > 0 && (pick == null || r.chance() > pick.chance())) pick = r;
		}
		if (pick == null) return null;
		double perBoss = Math.min(1, pick.chance() / 100 * pick.mfFactor());
		int mf = (int) Math.round((pick.mfFactor() - 1) * 100);
		String luck = pick.expected() > 0 ? percent(pick.luckPercent()) : "–";
		return pick.name() + ": " + chance(pick.chance()) + " × " + decimal(pick.mfFactor())
				+ (mf > 0 ? " (" + mf + " Magic Find)" : "") + " = " + String.format(Format.locale(), "%.2f %%", perBoss * 100)
				+ Lang.t(" pro Boss. ", " per boss. ")
				+ Format.separators(pick.eligible()) + Lang.t(" Bosse × ", " bosses × ") + String.format(Format.locale(), "%.2f %%", perBoss * 100)
				+ " = " + decimal(pick.expected()) + Lang.t(" erwartet. ", " expected. ")
				+ pick.drops() + " Drops ÷ " + decimal(pick.expected()) + " − 1 = " + luck + ".";
	}

	/** Rechte Kanten der Spalten (Spalte 0 = linke Kante des Namens). */
	private static int[] columns(int x, int w) {
		int end = x + w - 4;
		return new int[] {x + 4, end - 250, end - 200, end - 145, end - 90, end};
	}

	private void right(GuiGraphicsExtractor g, String s, int rightX, int y, int color) {
		Ui.draw(g, font, s, Ui.SMALL, rightX - Ui.width(font, s, Ui.SMALL), y, color);
	}

	private static int luckColor(double luck) {
		if (Double.isNaN(luck)) return Ui.TEXT_MUTED;
		return luck >= 0 ? GREEN : RED;
	}

	private static String percent(double p) {
		if (Double.isNaN(p)) return "–";
		return (p >= 0 ? "+" : "") + String.format(Format.locale(), "%.0f %%", p);
	}

	private static String decimal(double d) {
		return String.format(Format.locale(), d >= 10 ? "%.0f" : "%.2f", d);
	}

	/** 0.001 → "0,001 %", 10 → "10 %". */
	private static String chance(double c) {
		String s = BigDecimal.valueOf(c).stripTrailingZeros().toPlainString();
		if (Lang.german()) s = s.replace('.', ',');
		return s + " %";
	}

	private void resetButton(GuiGraphicsExtractor g, String type, int right, int y, int mx, int my) {
		String label = confirmReset ? Lang.t("Wirklich löschen?", "Really delete?") : Lang.t("Zurücksetzen", "Reset");
		int rw = Ui.width(font, label, Ui.SMALL) + 12;
		int rx = right - rw;
		boolean hover = hovered(mx, my, rx, y, rw, 15);
		Ui.box(g, rx, y, rw, 15, 4, confirmReset ? 0xFF3A1418 : (hover ? Ui.TILE_HOVER : 0xFF151A22),
				confirmReset ? 0xFFB33A48 : (hover ? Ui.TILE_BORDER_HOVER : Ui.TILE_BORDER));
		Ui.drawCentered(g, font, label, Ui.SMALL, rx + rw / 2, y + 4, confirmReset ? 0xFFFF8A96 : Ui.TEXT_MUTED, false);
		if (hover) addHotspot(g, rx, y, rw, 15, mx, my, () -> {
			if (confirmReset && System.currentTimeMillis() > confirmUntil - 3500) {
				LuckStats.reset(type);
				confirmReset = false;
			} else {
				confirmReset = true;
				confirmUntil = System.currentTimeMillis() + 4000;
			}
		});
	}
}
