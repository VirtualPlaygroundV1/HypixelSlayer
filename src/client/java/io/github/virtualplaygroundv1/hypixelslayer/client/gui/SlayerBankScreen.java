package io.github.virtualplaygroundv1.hypixelslayer.client.gui;

import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;
import io.github.virtualplaygroundv1.hypixelslayer.client.gui.SlayerHistoryScreen.SlayerEntry;
import io.github.virtualplaygroundv1.hypixelslayer.client.hud.SlayerHud;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.BankGuard;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.Format;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.KillStats;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Bank-Wächter (/slayer bank): was Auto-Slayer von der Bank abgebucht hat, Limits und die letzten 14 Tage. */
public class SlayerBankScreen extends SlayerPageScreen {
	private static final int ROW = 12;
	private static final int BAR_TRACK = 0xC01A202A;

	public SlayerBankScreen(Screen parent) {
		super(parent);
	}

	@Override
	protected String title() {
		return Lang.t("Bank-Wächter", "Bank Guard");
	}

	@Override
	protected String hint() {
		return Lang.t("Was Auto-Slayer von der Bank abbucht", "What auto-slayer takes from your bank");
	}

	@Override
	protected String settingsCategory() {
		return "Profit-Tracker";
	}

	@Override
	protected String sidebarInfo(SlayerEntry e) {
		BankGuard.Day d = BankGuard.day(BankGuard.today());
		long today = d != null ? d.totalFor(e.type()) : 0;
		return Lang.t("heute ", "today ") + Format.fixedShort(today);
	}

	@Override
	protected int content(GuiGraphicsExtractor g, int x, int y, int w, int mx, int my) {
		if (!BankGuard.enabled()) {
			Ui.draw(g, font, Lang.t("Der Bank-Wächter ist ausgeschaltet.", "The bank guard is turned off."), Ui.REGULAR, x + 2, y, Ui.TEXT_MUTED);
			Ui.draw(g, font, Lang.t("Einschalten unter Einstellungen → Profit-Tracker → Bank-Wächter.",
					"Turn it on in Settings → Profit Tracker → Bank Guard."), Ui.SMALL, x + 2, y + 13, Ui.TEXT_DIM);
			return y + 30;
		}
		y = overview(g, x, y, w) + 8;
		y = slayerCard(g, x, y, w, mx, my) + 10;
		y = lastDays(g, x, y, w, mx, my);
		y += 6;
		for (String line : Ui.wrap(font, Lang.t(
				"Gezählt werden nur Abbuchungen von Auto-Slayer von der Bank (\"Took … coins from your bank for auto-slayer\"). "
						+ "Die Mod kann Auto-Slayer nicht selbst abschalten, sie warnt nur. Limits stellst du unter Einstellungen ein.",
				"Only auto-slayer withdrawals from the bank are counted (\"Took … coins from your bank for auto-slayer\"). "
						+ "The mod cannot turn off auto-slayer itself, it only warns. Set the limits in the settings."), Ui.SMALL, w)) {
			Ui.draw(g, font, line, Ui.SMALL, x, y, Ui.TEXT_DIM);
			y += 10;
		}
		return y;
	}

	// ------------------------------------------------------------------ Alle Slayer

	private int overview(GuiGraphicsExtractor g, int x, int y, int w) {
		BankGuard.Day d = BankGuard.day(BankGuard.today());
		long today = d != null ? d.total() : 0;
		long session = BankGuard.sessionCoins();
		long sLimit = BankGuard.sessionLimit(), dLimit = BankGuard.dayLimit();
		int h = 26 + STAT_H + 8 + 2 * 16 + 4;
		Ui.box(g, x, y, w, h, 5, 0xFF14223A, Ui.TILE_ACTIVE_BORDER);
		Ui.draw(g, font, Lang.t("Alle Slayer", "All slayers"), Ui.SEMIBOLD, x + 8, y + 8, Ui.TEXT);
		String since = Lang.t("gezählt seit ", "counted since ") + date(java.time.Instant.ofEpochMilli(BankGuard.since())
				.atZone(java.time.ZoneId.systemDefault()).toLocalDate());
		Ui.draw(g, font, since, Ui.SMALL, x + w - 8 - Ui.width(font, since, Ui.SMALL), y + 9, Ui.TEXT_MUTED);

		int sy = y + 26, gap = 6, fw = (w - 16 - gap * 3) / 4;
		statBox(g, x + 8, sy, fw, Lang.t("Diese Session", "This session"), Format.fixedShort(session),
				BankGuard.sessionQuests() + " Quests", limitColor(session, sLimit));
		statBox(g, x + 8 + (fw + gap), sy, fw, Lang.t("Heute", "Today"), Format.fixedShort(today),
				(d != null ? d.questsFor(null) : 0) + " Quests", limitColor(today, dLimit));
		statBox(g, x + 8 + (fw + gap) * 2, sy, fw, Lang.t("Letzte 7 Tage", "Last 7 days"), Format.fixedShort(BankGuard.lastDays(7, null)),
				Lang.t("Ø ", "Ø ") + Format.fixedShort(BankGuard.lastDays(7, null) / 7.0) + Lang.t(" pro Tag", " per day"), Ui.TEXT);
		statBox(g, x + 8 + (fw + gap) * 3, sy, fw, Lang.t("Gesamt", "Total"), Format.fixedShort(BankGuard.allTime(null)),
				Format.separators(BankGuard.allTimeQuests(null)) + " Quests", GOLD);

		int by = sy + STAT_H + 8;
		limitBar(g, Lang.t("Session-Limit", "Session limit"), session, sLimit, x + 8, by, w - 16);
		limitBar(g, Lang.t("Tageslimit", "Daily limit"), today, dLimit, x + 8, by + 16, w - 16);
		return y + h;
	}

	/** Beschriftung links, Balken in der Mitte, Wert rechts. */
	private void limitBar(GuiGraphicsExtractor g, String label, long used, long limit, int x, int y, int w) {
		int labelW = 74;
		Ui.draw(g, font, label, Ui.SMALL, x, y + 1, Ui.TEXT_MUTED);
		String value = limit > 0
				? Format.fixedShort(used) + " / " + Format.fixedShort(limit) + String.format(Format.locale(), " (%.0f %%)", used * 100.0 / limit)
				: Lang.t("kein Limit", "no limit");
		int vw = Ui.width(font, value, Ui.SMALL);
		int bx = x + labelW, bw = w - labelW - vw - 8;
		Ui.fillRounded(g, bx, y + 3, bw, 5, 2, BAR_TRACK);
		if (limit > 0) {
			double frac = Math.min(1, used / (double) limit);
			int filled = (int) Math.round(bw * frac);
			if (filled > 0) Ui.fillRounded(g, bx, y + 3, filled, 5, 2, limitColor(used, limit));
		}
		Ui.draw(g, font, value, Ui.SMALL, x + w - vw, y + 1, limit > 0 ? limitColor(used, limit) : Ui.TEXT_DIM);
	}

	private static int limitColor(long used, long limit) {
		if (limit <= 0) return Ui.TEXT;
		double f = used / (double) limit;
		return f >= 1 ? RED : f >= 0.8 ? GOLD : GREEN;
	}

	// ------------------------------------------------------------------ Gewählter Slayer

	private int slayerCard(GuiGraphicsExtractor g, int x, int y, int w, int mx, int my) {
		String type = selected.type();
		BankGuard.Day d = BankGuard.day(BankGuard.today());
		// Gesamt pro Tier
		Map<String, long[]> perCategory = new TreeMap<>((a, b) -> Integer.compare(KillStats.tier(b), KillStats.tier(a)));
		for (BankGuard.Day day : BankGuard.days().values()) {
			for (Map.Entry<String, Long> e : day.coins.entrySet()) {
				if (!e.getKey().startsWith(type)) continue;
				long[] v = perCategory.computeIfAbsent(e.getKey(), k -> new long[2]);
				v[0] += e.getValue();
				v[1] += day.quests.getOrDefault(e.getKey(), 0L);
			}
		}
		int h = 26 + STAT_H + 8 + Math.max(1, perCategory.size()) * ROW + 4;
		Ui.box(g, x, y, w, h, 5, Ui.TILE, Ui.TILE_BORDER);
		Ui.draw(g, font, type, Ui.SEMIBOLD, x + 8, y + 8, SlayerHud.bossColor(type));

		int sy = y + 26, gap = 6, fw = (w - 16 - gap * 3) / 4;
		statBox(g, x + 8, sy, fw, Lang.t("Heute", "Today"), Format.fixedShort(d != null ? d.totalFor(type) : 0),
				(d != null ? d.questsFor(type) : 0) + " Quests", Ui.TEXT);
		statBox(g, x + 8 + (fw + gap), sy, fw, Lang.t("Letzte 7 Tage", "Last 7 days"), Format.fixedShort(BankGuard.lastDays(7, type)), "", Ui.TEXT);
		statBox(g, x + 8 + (fw + gap) * 2, sy, fw, Lang.t("Gesamt", "Total"), Format.fixedShort(BankGuard.allTime(type)),
				Format.separators(BankGuard.allTimeQuests(type)) + " Quests", GOLD);
		long quests = BankGuard.allTimeQuests(type);
		statBox(g, x + 8 + (fw + gap) * 3, sy, fw, Lang.t("Ø pro Quest", "Ø per quest"),
				quests > 0 ? Format.fixedShort(BankGuard.allTime(type) / (double) quests) : "–", Lang.t("von der Bank", "from bank"), Ui.TEXT);

		int ly = sy + STAT_H + 8;
		if (perCategory.isEmpty()) {
			Ui.draw(g, font, Lang.t("Noch keine Abbuchungen für diesen Slayer.", "No withdrawals for this slayer yet."), Ui.SMALL, x + 8, ly, Ui.TEXT_DIM);
		}
		for (Map.Entry<String, long[]> e : perCategory.entrySet()) {
			String left = "Tier " + e.getKey().substring(e.getKey().lastIndexOf(' ') + 1) + "  ·  " + Format.separators(e.getValue()[1]) + " Quests";
			Ui.draw(g, font, left, Ui.SMALL, x + 8, ly, Ui.TEXT_MUTED);
			String right = Format.fixedShort(e.getValue()[0]);
			Ui.draw(g, font, right, Ui.SMALL, x + w - 8 - Ui.width(font, right, Ui.SMALL), ly, GOLD);
			ly += ROW;
		}
		return y + h;
	}

	// ------------------------------------------------------------------ Letzte 14 Tage

	private int lastDays(GuiGraphicsExtractor g, int x, int y, int w, int mx, int my) {
		Ui.draw(g, font, Lang.t("Letzte 14 Tage", "Last 14 days"), Ui.SEMIBOLD, x + 2, y, Ui.CYAN);
		String legend = Lang.t("hell = ", "light = ") + selected.shortName();
		Ui.draw(g, font, legend, Ui.SMALL, x + w - Ui.width(font, legend, Ui.SMALL), y + 1, Ui.TEXT_DIM);
		y += 14;
		List<LocalDate> dates = new ArrayList<>();
		for (int i = 0; i < 14; i++) dates.add(LocalDate.now().minusDays(i));
		long max = 1;
		for (LocalDate date : dates) {
			BankGuard.Day d = BankGuard.day(date.toString());
			if (d != null) max = Math.max(max, d.total());
		}
		long dLimit = BankGuard.dayLimit();
		int labelW = 62, valueW = 52;
		int bx = x + labelW, bw = w - labelW - valueW - 6;
		for (LocalDate date : dates) {
			BankGuard.Day d = BankGuard.day(date.toString());
			long total = d != null ? d.total() : 0;
			long part = d != null ? d.totalFor(selected.type()) : 0;
			boolean hover = hovered(mx, my, x, y - 1, w, ROW);
			if (hover) {
				Ui.fillRounded(g, x, y - 2, w, ROW, 2, 0xFF161B23);
				tooltip = date(date) + "\n" + Lang.t("Alle Slayer: ", "All slayers: ") + Format.separators(total) + " Coins"
						+ (d != null ? " (" + d.questsFor(null) + " Quests)" : "")
						+ "\n" + selected.shortName() + ": " + Format.separators(part) + " Coins"
						+ (dLimit > 0 ? "\n" + Lang.t("Tageslimit: ", "Daily limit: ") + Format.fixedShort(dLimit) : "");
			}
			boolean isToday = date.equals(LocalDate.now());
			Ui.draw(g, font, isToday ? Lang.t("Heute", "Today") : date(date), Ui.SMALL, x + 2, y, isToday ? Ui.TEXT : Ui.TEXT_MUTED);
			Ui.fillRounded(g, bx, y + 2, bw, 6, 2, BAR_TRACK);
			int tw = (int) Math.round(bw * total / (double) max);
			int pw = (int) Math.round(bw * part / (double) max);
			if (tw > 0) Ui.fillRounded(g, bx, y + 2, tw, 6, 2, 0xFF3D6FB8);
			if (pw > 0) Ui.fillRounded(g, bx, y + 2, pw, 6, 2, Ui.CYAN);
			// Tageslimit als Strich
			if (dLimit > 0 && dLimit <= max) {
				int lx = bx + (int) Math.round(bw * dLimit / (double) max);
				g.fill(lx, y, lx + 1, y + 10, RED);
			}
			String v = total > 0 ? Format.fixedShort(total) : "–";
			Ui.draw(g, font, v, Ui.SMALL, x + w - Ui.width(font, v, Ui.SMALL), y, total > 0 ? (dLimit > 0 && total >= dLimit ? RED : Ui.TEXT) : Ui.TEXT_DIM);
			y += ROW;
		}
		return y;
	}

	private static String date(LocalDate d) {
		return d.format(DateTimeFormatter.ofPattern(Lang.german() ? "dd.MM.yyyy" : "MM/dd/yyyy"));
	}
}
