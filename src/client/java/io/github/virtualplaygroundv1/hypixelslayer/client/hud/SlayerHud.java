package io.github.virtualplaygroundv1.hypixelslayer.client.hud;

import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig.Option;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerOptions;
import io.github.virtualplaygroundv1.hypixelslayer.client.gui.SlayerHudEditorScreen;
import io.github.virtualplaygroundv1.hypixelslayer.client.gui.Ui;
import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.Format;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.ProfitTrackerDisplay;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SlayerProfitTracker;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.KillStats;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.RngMeter;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SlayerTracker;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SlayerTracker.HudStatus;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Dauerhafte Anzeigen: das Slayer-HUD (Quest-Fortschritt) und der Boss-Timer.
 * Welche Zeilen erscheinen, stellt der Spieler unter /slayer settings → HUD ein,
 * Position und Größe im Overlay-Editor (/slayer gui).
 */
public final class SlayerHud {
	private SlayerHud() {}

	private static final int MARGIN = 4;
	private static final int PAD = 5;
	private static final int LINE = 11;
	private static final int BAR_H = 4;
	private static final int MIN_WIDTH = 110;
	private static final int GAP = 4;
	public static final double MIN_SCALE = 0.5, MAX_SCALE = 3.0;
	/** So lange bleibt der Boss-Timer nach dem Kill mit der Endzeit stehen. */
	private static final long KILL_HOLD_NANOS = 5_000_000_000L;

	private static final int BG = 0x900D1015;
	private static final int BORDER = 0xB03A4352;
	private static final int BAR_TRACK = 0xC01A202A;
	private static final int LABEL = 0xFF9AA4B2;
	private static final int AMBER = 0xFFFFB547;
	private static final int RED = 0xFFFF4D5E;
	private static final int GREEN = 0xFF4ADE80;

	/** Die verschiebbaren Anzeigen. */
	public enum Element {
		HUD("hud", "Slayer-HUD", SlayerOptions.HUD),
		TIMER("timer", "Boss-Timer", SlayerOptions.BOSS_TIMER),
		PROFIT("profit", "Profit-Tracker", SlayerOptions.PROFIT_ENABLED),
		RNG("rng", "RNG-Meter", SlayerOptions.RNG_HUD),
		CARRY("carry", "Carrys", SlayerOptions.CARRY_HUD),
		BOSS("boss", "Boss-Hilfe", SlayerOptions.BH_PHASE_HUD),
		GOALS("goals", "Session-Ziele", SlayerOptions.GOALS_HUD);

		public final String id;
		public final String displayName;
		public final Option toggle;

		Element(String id, String displayName, Option toggle) {
			this.id = id;
			this.displayName = displayName;
			this.toggle = toggle;
		}

		public boolean enabled() {
			return SlayerConfig.get(toggle);
		}
	}

	/** Position und Größe auf dem Bildschirm (in GUI-Pixeln, inklusive Vergrößerung). */
	public record Bounds(int x, int y, int w, int h, double scale) {
		public boolean contains(double mx, double my) {
			return mx >= x && mx < x + w && my >= y && my < y + h;
		}
	}

	/** Vorschau über /slayer test hud: zeigt Beispieldaten bis zu diesem Zeitpunkt (System.nanoTime). */
	private static long previewUntil = 0;
	private static long previewStart = System.nanoTime();

	public static void startPreview() {
		previewStart = System.nanoTime();
		previewUntil = previewStart + 15_000_000_000L;
	}

	private static boolean preview() {
		return previewUntil != 0 && System.nanoTime() < previewUntil;
	}

	/** Eine Zeile im Kasten: Text (Beschriftung + Wert) oder Fortschrittsbalken. */
	private record Row(String label, String value, int valueColor, Ui.TextStyle style, double bar) {
		static Row text(String label, String value, int color) {
			return new Row(label, value, color, Ui.REGULAR, -1);
		}

		static Row title(String value, int color) {
			return new Row("", value, color, Ui.SEMIBOLD, -1);
		}

		static Row bar(double fraction) {
			return new Row("", "", 0, Ui.REGULAR, Math.max(0, Math.min(1, fraction)));
		}

		boolean isBar() {
			return bar >= 0;
		}
	}

	public static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		// Im Editor zeichnet der Editor die Anzeigen selbst
		if (mc.gui.screen() instanceof SlayerHudEditorScreen) return;
		boolean preview = preview();
		for (Element e : Element.values()) {
			if (!e.enabled()) continue;
			// Bei offenem Inventar/Menü zeichnet ProfitTrackerScreenHook den Tracker darüber (mit Klicks und Tooltips)
			if (e == Element.PROFIT && mc.gui.screen() instanceof AbstractContainerScreen<?>) continue;
			draw(g, mc.font, e, preview, g.guiWidth(), g.guiHeight());
		}
	}

	/** Kasten im Stil der Mod: halbtransparenter Hintergrund mit Rahmen (oder nichts bei "Nur Text"). */
	public static void drawPanel(GuiGraphicsExtractor g, int w, int h, boolean background) {
		if (!background) return;
		Ui.fillRounded(g, 0, 0, w, h, 4, BG);
		outlineRounded(g, w, h, BORDER);
	}

	/** Profit-Tracker: Einstellung "Tracker anzeigen" (0 = immer, 1 = nur im Inventar, 2 = nur im Slayer-Gebiet). */
	private static boolean profitVisible(boolean preview, boolean inventory) {
		if (preview) return true;
		return switch (SlayerConfig.choice(SlayerOptions.PROFIT_SHOW_WHERE)) {
			case 0 -> SlayerProfitTracker.hasCategory();
			case 1 -> inventory && SlayerProfitTracker.hasCategory();
			default -> SlayerProfitTracker.shouldShowDisplay();
		};
	}

	private static int[] size(Element e, Font font, boolean preview, boolean inventory) {
		if (e == Element.PROFIT) {
			return profitVisible(preview, inventory) ? ProfitTrackerDisplay.measure(font, preview, inventory) : new int[] {0, 0};
		}
		return measure(font, rows(e, preview));
	}

	// ------------------------------------------------------------------ Position und Größe

	public static double scale(Element e) {
		return SlayerConfig.getNumber(e.id + "_scale", 1.0);
	}

	public static void setScale(Element e, double scale) {
		SlayerConfig.setNumber(e.id + "_scale", Math.max(MIN_SCALE, Math.min(MAX_SCALE, Math.round(scale * 10) / 10.0)));
	}

	/** Speichert die linke obere Ecke als Anteil der Bildschirmgröße (bleibt bei anderer Auflösung an derselben Stelle). */
	public static void setPosition(Element e, int x, int y, int screenW, int screenH) {
		SlayerConfig.setNumber(e.id + "_x", x / (double) screenW);
		SlayerConfig.setNumber(e.id + "_y", y / (double) screenH);
	}

	public static void resetPosition(Element e) {
		SlayerConfig.removeNumber(e.id + "_x");
		SlayerConfig.removeNumber(e.id + "_y");
		SlayerConfig.removeNumber(e.id + "_scale");
	}

	/** @param preview true = Beispieldaten (Editor, /slayer test hud) */
	public static Bounds bounds(Element e, Font font, boolean preview, int screenW, int screenH) {
		return bounds(e, font, preview, false, screenW, screenH);
	}

	/** @param inventory true = Inventar offen (Profit-Tracker zeigt dann zusätzliche Knöpfe) */
	public static Bounds bounds(Element e, Font font, boolean preview, boolean inventory, int screenW, int screenH) {
		double scale = scale(e);
		int[] size = size(e, font, preview, inventory);
		int w = (int) Math.ceil(size[0] * scale);
		int h = (int) Math.ceil(size[1] * scale);

		int x, y;
		if (SlayerConfig.hasNumber(e.id + "_x")) {
			x = (int) Math.round(SlayerConfig.getNumber(e.id + "_x", 0) * screenW);
			y = (int) Math.round(SlayerConfig.getNumber(e.id + "_y", 0) * screenH);
		} else if (e == Element.TIMER && Element.HUD.enabled() && !SlayerConfig.hasNumber("hud_x")) {
			// Standard: direkt unter dem HUD
			Bounds hud = bounds(Element.HUD, font, preview, screenW, screenH);
			x = hud.x();
			y = hud.h() > 0 ? hud.y() + hud.h() + GAP : hud.y();
		} else if (e == Element.PROFIT) {
			// Standard: links, unterhalb von HUD und Boss-Timer
			x = MARGIN;
			y = screenH * 2 / 5;
		} else if (e == Element.CARRY) {
			// Standard: rechts, etwas unter der Bildschirmmitte
			x = screenW - w - MARGIN;
			y = screenH * 3 / 5;
		} else if (e == Element.BOSS) {
			// Standard: rechts, etwas über der Bildschirmmitte
			x = screenW - w - MARGIN;
			y = screenH * 2 / 5;
		} else if (e == Element.GOALS) {
			// Standard: rechts, im unteren Viertel
			x = screenW - w - MARGIN;
			y = screenH * 3 / 4;
		} else if (e == Element.RNG) {
			// Standard: oben rechts, unter den Effekt-Symbolen
			x = screenW - w - MARGIN;
			y = MARGIN + 52;
		} else {
			x = MARGIN;
			y = MARGIN;
		}
		// Immer ganz auf dem Bildschirm halten
		x = Math.max(0, Math.min(screenW - w, x));
		y = Math.max(0, Math.min(screenH - h, y));
		return new Bounds(x, y, w, h, scale);
	}

	/** Zeichnet eine Anzeige an ihrer gespeicherten Position. @return ihre Bounds (w/h = 0, wenn leer) */
	public static Bounds draw(GuiGraphicsExtractor g, Font font, Element e, boolean preview, int screenW, int screenH) {
		Bounds b = bounds(e, font, preview, screenW, screenH);
		if (b.w() == 0) return b;
		g.pose().pushMatrix();
		g.pose().translate(b.x(), b.y());
		g.pose().scale((float) b.scale(), (float) b.scale());
		if (e == Element.PROFIT) ProfitTrackerDisplay.draw(g, font, preview, false, Double.NaN, Double.NaN);
		else drawBox(g, font, rows(e, preview));
		g.pose().popMatrix();
		return b;
	}

	private static List<Row> rows(Element e, boolean preview) {
		return switch (e) {
			case HUD -> preview ? hudRowsPreview() : hudRows();
			case TIMER -> preview ? timerRowsPreview() : timerRows();
			case PROFIT -> new ArrayList<>();
			case RNG -> preview ? rngRowsPreview() : rngRows();
			case CARRY -> preview ? carryRowsPreview() : carryRows();
			case BOSS -> bossRows(preview);
			case GOALS -> goalRows(preview);
		};
	}


	// ------------------------------------------------------------------ Session-Ziele

	private static List<Row> goalRows(boolean preview) {
		List<Row> rows = new ArrayList<>();
		if (preview) {
			rows.add(Row.title(Lang.t("Session-Ziele", "Session Goals") + " · " + Lang.t("Alle Slayer", "All slayers"), Ui.CYAN));
			rows.add(Row.text(Lang.t("Bosse: ", "Bosses: "), "37 / 100 (37 %) · ~1 h 20 min", SlayerOptions.textColor()));
			rows.add(Row.bar(0.37));
			rows.add(Row.text("Profit: ", "18.2M / 50M (36 %) · ~1 h 45 min", SlayerOptions.textColor()));
			rows.add(Row.bar(0.36));
			return rows;
		}
		List<io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SessionGoals.Goal> goals =
				io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SessionGoals.goals();
		if (goals.isEmpty()) return rows;
		rows.add(Row.title(Lang.t("Session-Ziele", "Session Goals") + " · "
				+ io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SessionGoals.scopeName(), Ui.CYAN));
		for (io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SessionGoals.Goal g : goals) {
			rows.add(Row.text(g.label(), g.done() ? g.value() + "  ✔" : g.value(), g.done() ? GREEN : SlayerOptions.textColor()));
			rows.add(Row.bar(Math.min(1, g.fraction())));
		}
		return rows;
	}
	// ------------------------------------------------------------------ Boss-Hilfe (Phasen-Anzeige)

	private static List<Row> bossRows(boolean preview) {
		List<Row> rows = new ArrayList<>();
		List<io.github.virtualplaygroundv1.hypixelslayer.client.bosshelp.BossHelper.Line> lines = preview
				? io.github.virtualplaygroundv1.hypixelslayer.client.bosshelp.BossHelper.hudPreview()
				: io.github.virtualplaygroundv1.hypixelslayer.client.bosshelp.BossHelper.hudLines();
		for (io.github.virtualplaygroundv1.hypixelslayer.client.bosshelp.BossHelper.Line l : lines) {
			// Normaler weißer Text bekommt die gewählte Schriftfarbe
			int color = l.color() == 0xFFF0F3F6 ? SlayerOptions.textColor() : l.color();
			rows.add(l.title() ? Row.title(l.value(), color) : Row.text(l.label(), l.value(), color));
		}
		return rows;
	}

	// ------------------------------------------------------------------ Carries

	private static List<Row> carryRows() {
		List<Row> rows = new ArrayList<>();
		List<io.github.virtualplaygroundv1.hypixelslayer.client.carry.CarryManager.Customer> list = io.github.virtualplaygroundv1.hypixelslayer.client.carry.CarryManager.customers();
		if (list.isEmpty()) return rows;
		rows.add(Row.title(Lang.t("Carrys", "Carries"), PINK));
		for (io.github.virtualplaygroundv1.hypixelslayer.client.carry.CarryManager.Customer c : list) {
			io.github.virtualplaygroundv1.hypixelslayer.client.carry.CarryManager.Presence pr = io.github.virtualplaygroundv1.hypixelslayer.client.carry.CarryManager.presence(c.name);
			int nameColor = switch (pr) {
				case NEARBY -> GREEN;
				case LOBBY -> AMBER;
				case OFFLINE -> LABEL;
			};
			StringBuilder orders = new StringBuilder();
			for (io.github.virtualplaygroundv1.hypixelslayer.client.carry.CarryManager.Order o : c.orders) {
				if (!orders.isEmpty()) orders.append(", ");
				orders.append(o.done).append("/").append(o.requested).append(" ").append(io.github.virtualplaygroundv1.hypixelslayer.client.carry.CarryManager.shortCategory(o.category));
			}
			rows.add(Row.text(c.name + ": ", orders.toString(), c.allDone() ? GREEN : nameColor == LABEL ? SlayerOptions.textColor() : nameColor));
			int payColor = c.paid >= c.totalCost() ? GREEN : c.paid >= c.doneValue() ? AMBER : RED;
			if (SlayerConfig.get(SlayerOptions.CARRY_HUD_PAID)) {
				rows.add(Row.text(Lang.t("  Bezahlt: ", "  Paid: "), Format.fixedShort(c.paid) + " / " + Format.fixedShort(c.totalCost()), payColor));
			}
			StringBuilder info = new StringBuilder();
			if (SlayerConfig.get(SlayerOptions.CARRY_HUD_KILLS) && c.avgKill() > 0) {
				info.append("Ø ").append(String.format(Format.locale(), "%.1f s", c.avgKill()));
			}
			if (SlayerConfig.get(SlayerOptions.CARRY_HUD_LAST_BOSS) && c.lastBossAt > 0) {
				long s = (System.currentTimeMillis() - c.lastBossAt) / 1000;
				if (!info.isEmpty()) info.append(" · ");
				info.append(Lang.t("vor ", "")).append(String.format("%d:%02d", s / 60, s % 60)).append(Lang.t("", " ago"));
			}
			double rest = c.remainingSeconds();
			if (SlayerConfig.get(SlayerOptions.CARRY_HUD_REMAINING) && rest > 0) {
				if (!info.isEmpty()) info.append(" · ");
				info.append(Lang.t("noch ≈ ", "≈ ")).append(io.github.virtualplaygroundv1.hypixelslayer.client.slayer.RngMeter.hoursMinutes(rest)).append(Lang.t("", " left"));
			}
			if (!info.isEmpty()) rows.add(Row.text("  ", info.toString(), LABEL));
		}
		return rows;
	}

	private static List<Row> carryRowsPreview() {
		List<Row> rows = new ArrayList<>();
		rows.add(Row.title(Lang.t("Carrys", "Carries"), PINK));
		rows.add(Row.text("Steve: ", "7/10 Rev V", GREEN));
		if (SlayerConfig.get(SlayerOptions.CARRY_HUD_PAID)) rows.add(Row.text(Lang.t("  Bezahlt: ", "  Paid: "), "10,5M / 15,0M", AMBER));
		List<String> info = new ArrayList<>();
		if (SlayerConfig.get(SlayerOptions.CARRY_HUD_KILLS)) info.add(Lang.t("Ø 3,4 s", "Ø 3.4 s"));
		if (SlayerConfig.get(SlayerOptions.CARRY_HUD_LAST_BOSS)) info.add(Lang.t("vor 0:42", "0:42 ago"));
		if (SlayerConfig.get(SlayerOptions.CARRY_HUD_REMAINING)) info.add(Lang.t("noch ≈ 3m", "≈ 3m left"));
		if (!info.isEmpty()) rows.add(Row.text("  ", String.join(" · ", info), LABEL));
		return rows;
	}

	// ------------------------------------------------------------------ RNG-Meter

	private static final int PINK = 0xFFE879F9;

	private static List<Row> rngRows() {
		List<Row> rows = new ArrayList<>();
		RngMeter.Meter m = RngMeter.current();
		if (m == null) return rows;
		if (!m.hasGoal()) {
			rows.add(Row.title("RNG-Meter", PINK));
			rows.add(Row.text("", Lang.t("Kein Item gewählt – RNG-Meter bei Maddox öffnen", "No item selected – open the RNG meter at Maddox"), LABEL));
			return rows;
		}
		RngMeter.Plan p = RngMeter.currentPlan();
		if (p == null) {
			rows.add(Row.title("RNG: " + m.goalName, PINK));
			rows.add(Row.text("", Lang.t("RNG-Meter bei Maddox öffnen, um die benötigte XP zu lesen",
					"Open the RNG meter at Maddox to read the required XP"), LABEL));
			return rows;
		}
		double price = SlayerConfig.active(SlayerOptions.RNG_VALUE) ? RngMeter.goalPrice(m) : 0;
		addRngRows(rows, m.goalName, p, price);
		return rows;
	}

	private static List<Row> rngRowsPreview() {
		List<Row> rows = new ArrayList<>();
		RngMeter.Plan p = new RngMeter.Plan(1_234_500, 2_500_000, 676, false, 676 * 95.0, 676 * 91_200.0, "Revenant Horror V");
		addRngRows(rows, "Scythe Blade", p, SlayerConfig.active(SlayerOptions.RNG_VALUE) ? 21_500_000 : 0);
		return rows;
	}

	private static void addRngRows(List<Row> rows, String goal, RngMeter.Plan p, double price) {
		rows.add(Row.title("RNG: " + goal, PINK));
		String xp = String.format(Format.locale(), "%s / %s XP (%.1f %%)", Format.fixedShort(p.stored()), Format.fixedShort(p.needed()),
				p.fraction() * 100);
		rows.add(Row.text(Lang.t("Fortschritt: ", "Progress: "), xp, SlayerOptions.textColor()));
		rows.add(Row.bar(p.fraction()));
		List<String[]> lines = RngMeter.rows(p, price);
		for (int i = 0; i < lines.size(); i++) {
			// "Nächster Boss!" grün hervorheben
			boolean next = i == 0 && p.bosses() == 1;
			rows.add(Row.text(lines.get(i)[0], lines.get(i)[1], next ? GREEN : SlayerOptions.textColor()));
		}
	}

	// ------------------------------------------------------------------ Slayer-HUD

	private static List<Row> hudRows() {
		List<Row> rows = new ArrayList<>();
		if (!SlayerTracker.questVisible()) return rows;
		String boss = SlayerTracker.bossName();
		HudStatus status = SlayerTracker.hudStatus();
		double cur = SlayerTracker.progressCur(), max = SlayerTracker.progressMax();

		if (SlayerConfig.active(SlayerOptions.HUD_TITLE)) {
			rows.add(Row.title(boss != null ? boss : "Slayer-Quest", bossColor(boss)));
		}
		if (SlayerConfig.active(SlayerOptions.HUD_STATUS) && status != HudStatus.NONE) {
			rows.add(statusRow(status));
		}
		// Boss-ETA: 0 = aus, 1 = statt Prozent in der Fortschritts-Zeile, 2 = eigene Zeile
		int etaMode = SlayerConfig.choice(SlayerOptions.HUD_ETA);
		String eta = status != HudStatus.BOSS_ALIVE ? etaText(SlayerTracker.etaSeconds()) : null;
		if (max > 0) {
			if (SlayerConfig.active(SlayerOptions.HUD_PROGRESS)) rows.add(progressRow(cur, max, SlayerTracker.progressUnit(), etaMode == 1 ? eta : null));
			if (SlayerConfig.active(SlayerOptions.HUD_BAR)) rows.add(Row.bar(cur / max));
		}
		// Eigene Zeile bleibt während der Mob-Phase stehen ("–" ohne Schätzung), damit das HUD nicht springt
		boolean mobPhase = status == HudStatus.KILL_MOBS || status == HudStatus.SPAWN_SOON;
		if (mobPhase && (etaMode == 2 || etaMode == 1 && (max <= 0 || !SlayerConfig.active(SlayerOptions.HUD_PROGRESS)))) {
			rows.add(Row.text("Boss in: ", eta != null ? eta : "–", AMBER));
		}
		if (SlayerConfig.active(SlayerOptions.HUD_MAYOR)) {
			String mayor = io.github.virtualplaygroundv1.hypixelslayer.client.slayer.MayorInfo.hudText();
			if (mayor != null) rows.add(Row.text("Mayor: ", mayor, GREEN));
		}
		if (SlayerConfig.active(SlayerOptions.HUD_LAST_KILL)) {
			double last = SlayerTracker.lastKillSeconds();
			rows.add(Row.text(Lang.t("Letzter Kill: ", "Last kill: "), last >= 0 ? time(last, true) : "–", SlayerOptions.textColor()));
		}
		if (SlayerConfig.active(SlayerOptions.HUD_BEST_KILL) && SlayerConfig.get(SlayerOptions.KILL_STATS)) {
			KillStats.Stats s = KillStats.get(boss);
			rows.add(Row.text(Lang.t("Bestzeit: ", "Best: "), s != null && s.best > 0 ? time(s.best, true) : "–", AMBER));
		}
		return rows;
	}

	private static List<Row> hudRowsPreview() {
		List<Row> rows = new ArrayList<>();
		if (SlayerConfig.active(SlayerOptions.HUD_TITLE)) rows.add(Row.title("Revenant Horror IV", bossColor("Revenant Horror IV")));
		if (SlayerConfig.active(SlayerOptions.HUD_STATUS)) rows.add(statusRow(HudStatus.KILL_MOBS));
		int etaMode = SlayerConfig.choice(SlayerOptions.HUD_ETA);
		if (SlayerConfig.active(SlayerOptions.HUD_PROGRESS)) rows.add(progressRow(1840, 2400, "XP", etaMode == 1 ? etaText(35) : null));
		if (SlayerConfig.active(SlayerOptions.HUD_BAR)) rows.add(Row.bar(1840 / 2400.0));
		if (etaMode == 2 || etaMode == 1 && !SlayerConfig.active(SlayerOptions.HUD_PROGRESS)) rows.add(Row.text("Boss in: ", etaText(35), AMBER));
		if (SlayerConfig.active(SlayerOptions.HUD_MAYOR)) rows.add(Row.text("Mayor: ", Lang.t("Aatrox · +25 % XP · Quests ½ Preis", "Aatrox · +25 % XP · quests ½ price"), GREEN));
		if (SlayerConfig.active(SlayerOptions.HUD_LAST_KILL)) rows.add(Row.text(Lang.t("Letzter Kill: ", "Last kill: "), time(42.3, true), SlayerOptions.textColor()));
		if (SlayerConfig.active(SlayerOptions.HUD_BEST_KILL)) rows.add(Row.text(Lang.t("Bestzeit: ", "Best: "), time(31.8, true), AMBER));
		return rows;
	}

	private static Row statusRow(HudStatus status) {
		return switch (status) {
			case KILL_MOBS -> Row.text("Status: ", Lang.t("Mobs töten", "Kill mobs"), SlayerOptions.textColor());
			case SPAWN_SOON -> Row.text("Status: ", Lang.t("Boss bald!", "Boss soon!"), AMBER);
			case BOSS_ALIVE -> Row.text("Status: ", Lang.t("Boss lebt", "Boss alive"), RED);
			case CLAIM -> Row.text("Status: ", Lang.t("Quest abholen", "Claim quest"), GREEN);
			case NONE -> Row.text("Status: ", "–", SlayerOptions.textColor());
		};
	}

	/** "1.840 / 2.400 XP (77 %)", mit Boss-ETA statt Prozent: "1.840 / 2.400 XP · Boss in ~0:35". */
	private static Row progressRow(double cur, double max, String unit, String eta) {
		String value = eta != null
				? String.format(Format.locale(), "%,.0f / %,.0f %s · Boss in %s", cur, max, unit, eta)
				: String.format(Format.locale(), "%,.0f / %,.0f %s (%d %%)", cur, max, unit, (int) Math.floor(cur / max * 100));
		return Row.text(Lang.t("Fortschritt: ", "Progress: "), value, SlayerOptions.textColor());
	}

	/** "~0:35", null = keine Schätzung. */
	private static String etaText(double seconds) {
		if (seconds < 0) return null;
		return "~" + time(Math.max(1, Math.ceil(seconds)), false);
	}

	// ------------------------------------------------------------------ Boss-Timer

	private static List<Row> timerRows() {
		List<Row> rows = new ArrayList<>();
		boolean showQuest = SlayerConfig.active(SlayerOptions.TIMER_QUEST_TIME);
		if (SlayerTracker.bossAlive()) {
			double boss = SlayerTracker.bossSeconds();
			rows.add(Row.text("Boss: ", boss >= 0 ? time(boss, false) : "–:––", SlayerOptions.textColor()));
			if (showQuest) {
				double quest = SlayerTracker.questSeconds();
				if (quest >= 0) rows.add(Row.text("Quest: ", time(quest, false), SlayerOptions.textColor()));
			}
		} else if (SlayerTracker.lastKillAt() != 0 && System.nanoTime() - SlayerTracker.lastKillAt() < KILL_HOLD_NANOS) {
			// Kurz nach dem Kill die Endzeit stehen lassen
			double kill = SlayerTracker.lastKillSeconds();
			if (kill >= 0) rows.add(Row.text("Boss: ", time(kill, true), GREEN));
			double quest = SlayerTracker.lastQuestSeconds();
			if (showQuest && quest >= 0) rows.add(Row.text("Quest: ", time(quest, true), GREEN));
		}
		return rows;
	}

	private static List<Row> timerRowsPreview() {
		List<Row> rows = new ArrayList<>();
		double elapsed = ((System.nanoTime() - previewStart) / 1e9) % 60;
		rows.add(Row.text("Boss: ", time(elapsed, false), SlayerOptions.textColor()));
		if (SlayerConfig.active(SlayerOptions.TIMER_QUEST_TIME)) rows.add(Row.text("Quest: ", time(49 + elapsed, false), SlayerOptions.textColor()));
		return rows;
	}

	// ------------------------------------------------------------------ Zeichnen

	/** @return {Breite, Höhe} des Kastens ohne Vergrößerung ({0, 0}, wenn leer) */
	private static int[] measure(Font font, List<Row> rows) {
		if (rows.isEmpty()) return new int[] {0, 0};
		int contentW = 0, contentH = 0;
		boolean hasBar = false;
		for (Row r : rows) {
			if (r.isBar()) {
				hasBar = true;
				contentH += BAR_H + 4;
			} else {
				contentW = Math.max(contentW, Ui.width(font, r.label(), r.style()) + Ui.width(font, r.value(), r.style()));
				contentH += LINE;
			}
		}
		if (hasBar) contentW = Math.max(contentW, MIN_WIDTH);
		return new int[] {contentW + PAD * 2, contentH + PAD * 2 - 2};
	}

	/** Zeichnet den Kasten bei (0, 0); Position und Größe kommen aus der Pose. */
	private static void drawBox(GuiGraphicsExtractor g, Font font, List<Row> rows) {
		boolean background = SlayerConfig.get(SlayerOptions.HUD_BACKGROUND);
		int[] size = measure(font, rows);
		int contentW = size[0] - PAD * 2;

		if (background) {
			Ui.fillRounded(g, 0, 0, size[0], size[1], 4, BG);
			outlineRounded(g, size[0], size[1], BORDER);
		}

		int cy = PAD;
		for (Row r : rows) {
			if (r.isBar()) {
				int filled = (int) Math.round(contentW * r.bar());
				Ui.fillRounded(g, PAD, cy + 1, contentW, BAR_H, 2, BAR_TRACK);
				int color = r.bar() >= SlayerTracker.spawnSoonThreshold() ? AMBER : Ui.CYAN;
				if (filled > 0) Ui.fillRounded(g, PAD, cy + 1, filled, BAR_H, 2, color);
				cy += BAR_H + 4;
			} else {
				int tx = PAD;
				if (!r.label().isEmpty()) {
					Ui.draw(g, font, r.label(), r.style(), tx, cy, LABEL, !background);
					tx += Ui.width(font, r.label(), r.style());
				}
				Ui.draw(g, font, r.value(), r.style(), tx, cy, r.valueColor(), !background);
				cy += LINE;
			}
		}
	}

	/** 1 px Rahmen mit abgerundeten Ecken (Radius 4), ohne die Fläche zu überdecken. */
	private static void outlineRounded(GuiGraphicsExtractor g, int w, int h, int color) {
		// Passt zur Rundung von Ui.fillRounded mit Radius 4 (Zeile 0 ab x=2, Zeile 1 ab x=1)
		g.fill(2, 0, w - 2, 1, color);
		g.fill(2, h - 1, w - 2, h, color);
		g.fill(0, 2, 1, h - 2, color);
		g.fill(w - 1, 2, w, h - 2, color);
		g.fill(1, 1, 2, 2, color);
		g.fill(w - 2, 1, w - 1, 2, color);
		g.fill(1, h - 2, 2, h - 1, color);
		g.fill(w - 2, h - 2, w - 1, h - 1, color);
	}

	/** z. B. "0:23" (live) oder "0:42,3" (Endzeit). */
	private static String time(double seconds, boolean tenths) {
		int m = (int) (seconds / 60);
		double s = seconds - m * 60;
		if (tenths) return String.format(Format.locale(), "%d:%04.1f", m, s);
		return String.format(Format.locale(), "%d:%02d", m, (int) s);
	}

	/** Farbe der Überschrift je nach Slayer-Typ. */
	public static int bossColor(String boss) {
		if (boss == null) return Ui.CYAN;
		if (boss.startsWith("Revenant") || boss.startsWith("Atoned")) return 0xFF6BD68A;
		if (boss.startsWith("Tarantula") || boss.startsWith("Conjoined")) return 0xFFB08A6A;
		if (boss.startsWith("Sven")) return 0xFFE6E9ED;
		if (boss.startsWith("Voidgloom")) return 0xFFC77DFF;
		if (boss.startsWith("Inferno")) return 0xFFFF9447;
		if (boss.startsWith("Riftstalker")) return 0xFFFF5C7A;
		return Ui.CYAN;
	}
}
