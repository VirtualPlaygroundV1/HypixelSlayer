package io.github.virtualplaygroundv1.hypixelslayer.client.gui;

import io.github.virtualplaygroundv1.hypixelslayer.client.HypixelSlayerClient;
import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig.Option;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerOptions;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SlayerProfitTracker;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.LanguageSelectScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Einstellungsseite: Kategorien links, Schalter rechts, Suche oben. */
public class SlayerSettingsScreen extends Screen {
	private static final int TOP_BAR = 26;
	private static final int SIDEBAR = 100;
	/** Breite des Zahlenfelds "− 60 +". */
	private static final int STEPPER_W = 78;
	/** Breite vom ▶-Knopf zum Anhören eines Tons. */
	private static final int PREVIEW_W = 18;
	/** Reiter, deren Abschnitte man einklappen kann (getestet im Reiter Sounds, jetzt in allen Reitern). */
	private static final java.util.Set<String> COLLAPSIBLE = java.util.Set.copyOf(SlayerConfig.CATEGORIES);

	private final Screen parent;
	private final List<Ui.Hotspot> hotspots = new ArrayList<>();
	/** Bereiche, in denen das Mausrad eine Zahl ändert. */
	private final List<NumberArea> numberAreas = new ArrayList<>();
	/** Zeilen mit Auswahl-Einstellung: Rechtsklick wählt die vorherige Möglichkeit. */
	private final List<NumberArea> selectAreas = new ArrayList<>();
	private String category = SlayerConfig.CATEGORIES.getFirst();
	private String search = "";
	private boolean searchFocused = false;
	private double scroll = 0;
	private int maxScroll = 0;
	private boolean shiftDown = false;

	/** Zahl, die gerade eingetippt wird (null = keine). */
	private Option editing = null;
	private String editText = "";

	private record NumberArea(int x, int y, int w, int h, Option option) {}

	public SlayerSettingsScreen(Screen parent) {
		super(Component.literal("Hypixel Slayer"));
		this.parent = parent;
	}

	/** Öffnet direkt eine bestimmte Kategorie, z. B. "Profit-Tracker". */
	public SlayerSettingsScreen(Screen parent, String category) {
		this(parent);
		if (SlayerConfig.CATEGORIES.contains(category)) this.category = category;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float partialTick) {
		super.extractRenderState(g, mx, my, partialTick);
		hotspots.clear();
		numberAreas.clear();
		selectAreas.clear();

		int pw = Math.min(width - 20, 480);
		int ph = Math.min(height - 16, 300);
		int px = (width - pw) / 2;
		int py = (height - ph) / 2;

		Ui.box(g, px, py, pw, ph, 6, Ui.PANEL, Ui.PANEL_BORDER);

		// ---------- Obere Leiste ----------
		boolean backHover = Ui.inside(mx, my, px + 6, py + 5, 16, 16);
		Ui.draw(g, font, "<", Ui.SEMIBOLD, px + 11, py + 9, backHover ? Ui.TEXT : Ui.TEXT_MUTED);
		addHotspot(g, px + 6, py + 5, 16, 16, mx, my, this::onClose);

		int searchW = Math.min(170, pw / 3);
		int searchX = px + pw - 28 - searchW;
		Ui.drawClipped(g, font, "Hypixel Slayer " + HypixelSlayerClient.version() + Lang.t(" für MC 26.2", " for MC 26.2"), Ui.SEMIBOLD,
				px + 28, py + 9, Ui.CYAN, searchX - px - 36);

		// Suchfeld
		boolean searchHover = Ui.inside(mx, my, searchX, py + 5, searchW, 16);
		Ui.box(g, searchX, py + 5, searchW, 16, 3, 0xFF0A0D11, searchFocused ? Ui.BLUE_BORDER : (searchHover ? 0xFF4A5363 : 0xFF3A4250));
		if (search.isEmpty() && !searchFocused) {
			Ui.draw(g, font, Lang.t("Alle Einstellungen durchsuchen…", "Search all settings…"), Ui.SMALL, searchX + 6, py + 10, Ui.TEXT_DIM);
		} else {
			String shown = search;
			while (!shown.isEmpty() && Ui.width(font, shown, Ui.REGULAR) > searchW - 14) shown = shown.substring(1);
			Ui.draw(g, font, shown, Ui.REGULAR, searchX + 6, py + 9, Ui.TEXT);
			if (searchFocused && (System.currentTimeMillis() / 500) % 2 == 0) {
				int cx = searchX + 6 + Ui.width(font, shown, Ui.REGULAR) + 1;
				g.fill(cx, py + 8, cx + 1, py + 18, Ui.TEXT);
			}
		}
		if (searchHover) g.requestCursor(CursorTypes.IBEAM);
		hotspots.add(new Ui.Hotspot(searchX, py + 5, searchW, 16, () -> searchFocused = true));

		// Schließen
		boolean closeHover = Ui.inside(mx, my, px + pw - 20, py + 5, 14, 16);
		Ui.draw(g, font, "x", Ui.SEMIBOLD, px + pw - 16, py + 9, closeHover ? Ui.TEXT : Ui.TEXT_MUTED);
		addHotspot(g, px + pw - 20, py + 5, 14, 16, mx, my, () -> minecraft.gui.setScreen(null));

		g.fill(px + 1, py + TOP_BAR, px + pw - 1, py + TOP_BAR + 1, Ui.PANEL_BORDER);

		// ---------- Seitenleiste ----------
		g.fill(px + 1, py + TOP_BAR + 1, px + SIDEBAR, py + ph - 3, Ui.SIDEBAR);
		g.fill(px + SIDEBAR, py + TOP_BAR + 1, px + SIDEBAR + 1, py + ph - 1, Ui.PANEL_BORDER);
		int cy = py + TOP_BAR + 6;
		for (String cat : SlayerConfig.CATEGORIES) {
			boolean selected = search.isEmpty() && cat.equals(category);
			boolean hover = Ui.inside(mx, my, px + 5, cy, SIDEBAR - 10, 18);
			if (selected) {
				Ui.box(g, px + 5, cy, SIDEBAR - 10, 18, 3, 0xFF16243A, Ui.TILE_ACTIVE_BORDER);
			} else if (hover) {
				Ui.fillRounded(g, px + 5, cy, SIDEBAR - 10, 18, 3, 0xFF161B23);
			}
			Ui.draw(g, font, SlayerOptions.label(cat), Ui.REGULAR, px + 12, cy + 5, selected || hover ? Ui.TEXT : Ui.TEXT_MUTED);
			final String c = cat;
			addHotspot(g, px + 5, cy, SIDEBAR - 10, 18, mx, my, () -> {
				category = c;
				search = "";
				searchFocused = false;
				scroll = 0;
			});
			cy += 21;
		}

		// ---------- Inhalt ----------
		int cx = px + SIDEBAR + 12;
		int cw = pw - SIDEBAR - 24;
		int top = py + TOP_BAR + 1;
		int bottom = py + ph - 2;

		Map<String, List<Option>> sections = new LinkedHashMap<>();
		String heading;
		if (search.isBlank()) {
			heading = SlayerOptions.label(category);
			for (Option o : SlayerConfig.OPTIONS) {
				if (o.category().equals(category)) {
					sections.computeIfAbsent(SlayerOptions.label(o.section()), k -> new ArrayList<>()).add(o);
				}
			}
		} else {
			heading = Lang.t("Suchergebnisse", "Search results");
			String q = search.toLowerCase(Locale.ROOT).trim();
			for (Option o : SlayerConfig.OPTIONS) {
				// In beiden Sprachen suchen
				String hay = (o.name() + " " + o.description() + " " + o.displayName() + " " + o.displayDescription() + " "
						+ o.section() + " " + o.category()).toLowerCase(Locale.ROOT);
				if (hay.contains(q)) {
					sections.computeIfAbsent(SlayerOptions.label(o.category()) + " · " + SlayerOptions.label(o.section()),
							k -> new ArrayList<>()).add(o);
				}
			}
		}

		g.enableScissor(px + SIDEBAR + 1, top, px + pw - 1, bottom);
		int y = top + 10 - (int) scroll;
		Ui.draw(g, font, heading, Ui.HEADING, cx, y + 3, Ui.TEXT);
		y += 24;

		// Knöpfe oben in einzelnen Kategorien
		String open = Lang.t("Öffnen", "Open");
		if (search.isBlank() && category.equals("Allgemein")) {
			y = actionRow(g, mx, my, cx, cw, y, top, bottom, Lang.t("Minecraft-Sprache", "Minecraft Language"),
					Lang.t("Öffnet die Spracheinstellungen von Minecraft.", "Opens Minecraft's language settings."), open, false,
					() -> minecraft.gui.setScreen(new LanguageSelectScreen(this, minecraft.options, minecraft.getLanguageManager())));
			y += 6;
		}
		if (search.isBlank() && category.equals("HUD")) {
			y = actionRow(g, mx, my, cx, cw, y, top, bottom, Lang.t("Overlays verschieben", "Move Overlays"),
					Lang.t("Position und Größe von HUD, Boss-Timer und Profit-Tracker ändern.",
							"Change position and size of HUD, boss timer and profit tracker."), open, false,
					() -> minecraft.gui.setScreen(new SlayerHudEditorScreen(this)));
			y += 6;
		}
		if (search.isBlank() && category.equals("Profit")) {
			y = actionRow(g, mx, my, cx, cw, y, top, bottom, Lang.t("Profit-Historie", "Profit History"),
					Lang.t("Die letzten 10 Sessions pro Slayer ansehen.",
							"View the last 10 sessions per slayer."), open, false,
					() -> minecraft.gui.setScreen(new SlayerHistoryScreen(this)));
			y = actionRow(g, mx, my, cx, cw, y, top, bottom, Lang.t("Verkaufen", "Selling"),
					Lang.t("Slayer-Drops im Inventar mit bestem Verkaufsweg und Gesamtwert.",
							"Slayer drops in your inventory with the best way to sell and total value."), open, false,
					() -> minecraft.gui.setScreen(new SlayerSellScreen(this)));
			y = actionRow(g, mx, my, cx, cw, y, top, bottom, Lang.t("Bank-Wächter", "Bank Guard"),
					Lang.t("Was Auto-Slayer von der Bank abbucht, Limits und die letzten 14 Tage.",
							"What auto-slayer takes from your bank, limits and the last 14 days."), open, false,
					() -> minecraft.gui.setScreen(new SlayerBankScreen(this)));
			y = actionRow(g, mx, my, cx, cw, y, top, bottom, Lang.t("Profit-Tracker verschieben", "Move Profit Tracker"),
					Lang.t("Position und Größe auf dem Bildschirm ändern.",
							"Change position and size on screen."), open, false,
					() -> minecraft.gui.setScreen(new SlayerHudEditorScreen(this)));
			y = actionRow(g, mx, my, cx, cw, y, top, bottom, Lang.t("Gesamt zurücksetzen", "Reset Total"),
					Lang.t("Aktuellen Slayer-Typ zurücksetzen, mit Bestätigung im Chat.",
							"Reset the current slayer type, confirmed in chat."),
					Lang.t("Zurücksetzen", "Reset"), true,
					() -> {
						minecraft.gui.setScreen(null);
						SlayerProfitTracker.resetCommand();
					});
			y += 6;
		}

		if (search.isBlank() && category.equals("Carrys")) {
			y = actionRow(g, mx, my, cx, cw, y, top, bottom, Lang.t("Carry-Tracker öffnen", "Open Carry Tracker"),
					Lang.t("Kunden, Aufträge, Zahlungen, Preisliste und Einnahmen.",
							"Customers, orders, payments, price list and earnings."), open, false,
					() -> minecraft.gui.setScreen(new SlayerCarryScreen(this)));
			y = actionRow(g, mx, my, cx, cw, y, top, bottom, Lang.t("Carry-HUD verschieben", "Move Carry HUD"),
					Lang.t("Position und Größe auf dem Bildschirm ändern.", "Change position and size on screen."), open, false,
					() -> minecraft.gui.setScreen(new SlayerHudEditorScreen(this)));
			y += 6;
		}
		if (search.isBlank() && category.equals("Statistik")) {
			y = actionRow(g, mx, my, cx, cw, y, top, bottom, Lang.t("Kill-Zeit-Statistik", "Kill Time Statistics"),
					Lang.t("Bestzeit, Durchschnitt, Median und die letzten 50 Kills pro Tier.",
							"Personal best, average, median and the last 50 kills per tier."), open, false,
					() -> minecraft.gui.setScreen(new SlayerKillStatsScreen(this)));
			y = actionRow(g, mx, my, cx, cw, y, top, bottom, Lang.t("Cocoon-Bilanz", "Cocoon Balance"),
					Lang.t("Cocoon-Rate und was dir der Primordial Belt an Coins und Zeit spart.",
							"Cocoon rate and how many coins and how much time the Primordial Belt saves you."), open, false,
					() -> minecraft.gui.setScreen(new SlayerCocoonScreen(this)));
			y = actionRow(g, mx, my, cx, cw, y, top, bottom, Lang.t("Glücks-Meter", "Luck Meter"),
					Lang.t("Erwartete gegen echte Drops und Pechsträhnen pro Item.",
							"Expected vs. actual drops and dry streaks per item."), open, false,
					() -> minecraft.gui.setScreen(new SlayerLuckScreen(this)));
			y = actionRow(g, mx, my, cx, cw, y, top, bottom, Lang.t("Level-Prognose", "Level Forecast"),
					Lang.t("Bosse, Kosten und Zeit bis zum nächsten Slayer-Level und Level-Guide.",
							"Bosses, costs and time until the next slayer level and level guide."), open, false,
					() -> minecraft.gui.setScreen(new SlayerLevelScreen(this)));
			y = actionRow(g, mx, my, cx, cw, y, top, bottom, Lang.t("Ziele zurücksetzen", "Reset Goals"),
					Lang.t("Startet die Session für die Session-Ziele neu (Bosse, Profit und Zeit wieder ab 0).",
							"Starts the session for the session goals over (bosses, profit and time from 0 again)."),
					Lang.t("Zurücksetzen", "Reset"), true,
					io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SessionGoals::reset);
			y += 6;
		}

		if (sections.isEmpty()) {
			Ui.draw(g, font, Lang.t("Keine Einstellungen gefunden.", "No settings found."), Ui.REGULAR, cx + 2, y, Ui.TEXT_MUTED);
			y += 14;
		}

		for (Map.Entry<String, List<Option>> section : sections.entrySet()) {
			// Einklappbare Abschnitte (alle Reiter, ohne Suche). Zustand bleibt gespeichert.
			boolean collapsible = search.isBlank() && COLLAPSIBLE.contains(category);
			String collapseKey = "ui_collapsed_" + category + "_" + section.getValue().getFirst().section();
			boolean collapsed = collapsible && SlayerConfig.getNumber(collapseKey, 0) == 1;
			if (collapsible) {
				boolean headHover = my >= top && my < bottom && Ui.inside(mx, my, cx - 2, y - 4, cw + 4, 17);
				if (headHover) Ui.fillRounded(g, cx - 2, y - 4, cw + 4, 17, 3, 0xFF161B23);
				Ui.draw(g, font, (collapsed ? "▶ " : "▼ ") + section.getKey(), Ui.SEMIBOLD, cx + 2, y, Ui.CYAN);
				String toggle = collapsed
						? Lang.t("aufklappen", "expand") + " (" + section.getValue().size() + ")"
						: Lang.t("zuklappen", "collapse");
				Ui.draw(g, font, toggle, Ui.SMALL, cx + cw - 2 - Ui.width(font, toggle, Ui.SMALL), y + 1, headHover ? Ui.TEXT : Ui.TEXT_MUTED);
				if (headHover) {
					hotspots.add(new Ui.Hotspot(cx - 2, Math.max(y - 4, top), cw + 4, 17, () -> {
						SlayerConfig.setNumber(collapseKey, collapsed ? 0 : 1);
						SlayerConfig.save();
					}));
					g.requestCursor(CursorTypes.POINTING_HAND);
				}
			} else {
				Ui.draw(g, font, section.getKey(), Ui.SEMIBOLD, cx + 2, y, Ui.CYAN);
			}
			y += 12;
			g.fill(cx, y, cx + cw, y + 1, Ui.PANEL_BORDER);
			y += 6;
			if (collapsed) {
				y += 4;
				continue;
			}

			for (Option o : section.getValue()) {
				// Unter-Einstellungen eingerückt; ausgegraut und gesperrt, solange die Haupteinstellung aus ist
				int indent = o.parent() != null ? 12 : 0;
				boolean enabled = o.parentEnabled();
				int controlW = o.isNumber() ? STEPPER_W : o.isSelect() ? selectWidth(o)
						: o.isChoice() ? Ui.segmentWidth(font, o.displayOff(), o.displayOn()) : 22;
				boolean preview = io.github.virtualplaygroundv1.hypixelslayer.client.config.SoundPreview.has(o);
				if (preview) controlW += PREVIEW_W + 6;
				List<FormattedCharSequence> lines = font.split(Ui.text(o.displayDescription(), Ui.SMALL), cw - indent - controlW - 22);
				int rowH = 12 + lines.size() * 9 + 6;
				boolean rowVisible = y + rowH > top && y < bottom;
				boolean hover = enabled && rowVisible && Ui.inside(mx, my, cx, Math.max(y - 3, top), cw, rowH) && my < bottom && my >= top;

				if (hover && !o.isNumber()) Ui.fillRounded(g, cx - 2, y - 3, cw + 4, rowH, 3, 0xFF11151B);
				if (indent > 0) g.fill(cx + 4, y - 1, cx + 5, y + rowH - 5, enabled ? Ui.PANEL_BORDER : 0xFF1A1F27);
				Ui.draw(g, font, o.displayName(), Ui.REGULAR, cx + 2 + indent, y, enabled ? Ui.TEXT : Ui.TEXT_DIM);
				int ly = y + 12;
				for (FormattedCharSequence line : lines) {
					g.text(font, line, cx + 2 + indent, ly, enabled ? Ui.TEXT_MUTED : Ui.TEXT_DIM, false);
					ly += 9;
				}

				if (o.isNumber()) {
					stepper(g, o, cx + cw - 4 - STEPPER_W, y + (rowH - 6 - 16) / 2, enabled && rowVisible, mx, my, top, bottom);
				} else if (o.isSelect()) {
					int sx = cx + cw - 4 - controlW, sy = y + (rowH - 6 - 14) / 2;
					select(g, o, sx, sy, controlW, enabled, hover);
					if (hover) {
						// Links: nächste Möglichkeit, rechts: vorherige, Mausrad geht auch
						hotspots.add(new Ui.Hotspot(cx, Math.max(y - 3, top), cw, rowH, () -> cycle(o, 1)));
						selectAreas.add(new NumberArea(cx, Math.max(y - 3, top), cw, rowH, o));
						numberAreas.add(new NumberArea(sx, sy, controlW, 14, o));
						g.requestCursor(CursorTypes.POINTING_HAND);
					}
				} else {
					boolean value = SlayerConfig.get(o);
					if (o.isChoice()) {
						Ui.segmented(g, font, cx + cw - 4 - controlW, y + (rowH - 6 - 14) / 2, o.displayOff(), o.displayOn(), value, hover);
					} else {
						Ui.toggle(g, cx + cw - 26, y + (rowH - 6 - 12) / 2, value && enabled, hover);
					}
					if (preview) {
						// ▶ Ton anhören (geht auch, wenn der Ton ausgeschaltet ist)
						int bx = cx + cw - 26 - 6 - PREVIEW_W, by = y + (rowH - 6 - 14) / 2;
						boolean bh = rowVisible && my >= top && my < bottom && Ui.inside(mx, my, bx, by, PREVIEW_W, 14);
						Ui.box(g, bx, by, PREVIEW_W, 14, 4, bh ? 0xFF161B23 : 0xFF11151B, bh ? Ui.BLUE_BORDER : 0xFF3A4250);
						Ui.drawCentered(g, font, "▶", Ui.SMALL, bx + PREVIEW_W / 2, by + 3, bh ? Ui.TEXT : Ui.TEXT_MUTED, false);
						if (bh) {
							hotspots.add(new Ui.Hotspot(bx, by, PREVIEW_W, 14,
									() -> io.github.virtualplaygroundv1.hypixelslayer.client.config.SoundPreview.play(o)));
							g.requestCursor(CursorTypes.POINTING_HAND);
						}
					}
					if (hover) {
						hotspots.add(new Ui.Hotspot(cx, Math.max(y - 3, top), cw, rowH, () -> SlayerConfig.set(o, !SlayerConfig.get(o))));
						g.requestCursor(CursorTypes.POINTING_HAND);
					}
				}
				y += rowH + 2;
			}
			y += 8;
		}
		g.disableScissor();

		int contentHeight = (y + (int) scroll) - top;
		maxScroll = Math.max(0, contentHeight - (bottom - top));
		if (scroll > maxScroll) scroll = maxScroll;

		// Scrollbalken
		if (maxScroll > 0) {
			int trackH = bottom - top - 8;
			int barH = Math.max(20, trackH * (bottom - top) / contentHeight);
			int barY = top + 4 + (int) ((trackH - barH) * (scroll / maxScroll));
			Ui.fillRounded(g, px + pw - 6, barY, 3, barH, 1, 0xFF3A4250);
		}
	}

	/** Zahlenfeld "−  60  +": Klick auf −/+ ändert um 1 (Shift: 10), Klick auf die Zahl zum Eintippen, Mausrad geht auch. */
	private void stepper(GuiGraphicsExtractor g, Option o, int x, int y, boolean active, int mx, int my, int top, int bottom) {
		int h = 16, bw = 16;
		boolean inView = my >= top && my < bottom;
		boolean hoverBox = active && inView && Ui.inside(mx, my, x, y, STEPPER_W, h);
		Ui.box(g, x, y, STEPPER_W, h, 4, 0xFF0A0D11, editing == o ? Ui.BLUE_BORDER : (hoverBox ? Ui.BLUE_BORDER : 0xFF3A4250));

		boolean minusHover = active && inView && Ui.inside(mx, my, x, y, bw, h);
		boolean plusHover = active && inView && Ui.inside(mx, my, x + STEPPER_W - bw, y, bw, h);
		Ui.drawCentered(g, font, "-", Ui.SEMIBOLD, x + bw / 2, y + 4, minusHover ? Ui.TEXT : (active ? Ui.TEXT_MUTED : Ui.TEXT_DIM), false);
		Ui.drawCentered(g, font, "+", Ui.SEMIBOLD, x + STEPPER_W - bw / 2, y + 4, plusHover ? Ui.TEXT : (active ? Ui.TEXT_MUTED : Ui.TEXT_DIM), false);
		g.fill(x + bw, y + 3, x + bw + 1, y + h - 3, 0xFF2A313D);
		g.fill(x + STEPPER_W - bw - 1, y + 3, x + STEPPER_W - bw, y + h - 3, 0xFF2A313D);

		String value = editing == o ? editText : String.valueOf(SlayerConfig.getInt(o));
		int textX = x + STEPPER_W / 2 - Ui.width(font, value, Ui.REGULAR) / 2;
		Ui.draw(g, font, value, Ui.REGULAR, textX, y + 4, active ? Ui.TEXT : Ui.TEXT_DIM);
		if (editing == o && (System.currentTimeMillis() / 500) % 2 == 0) {
			int caret = textX + Ui.width(font, value, Ui.REGULAR) + 1;
			g.fill(caret, y + 3, caret + 1, y + h - 3, Ui.TEXT);
		}
		if (!active) return;

		hotspots.add(new Ui.Hotspot(x, y, bw, h, () -> step(o, -1)));
		hotspots.add(new Ui.Hotspot(x + STEPPER_W - bw, y, bw, h, () -> step(o, 1)));
		hotspots.add(new Ui.Hotspot(x + bw, y, STEPPER_W - 2 * bw, h, () -> {
			editing = o;
			editText = String.valueOf(SlayerConfig.getInt(o));
		}));
		numberAreas.add(new NumberArea(x, y, STEPPER_W, h, o));
		if (minusHover || plusHover) g.requestCursor(CursorTypes.POINTING_HAND);
		else if (hoverBox) g.requestCursor(CursorTypes.IBEAM);
	}

	/** Breite der Auswahl "< Nur Session >": so breit wie die längste Möglichkeit. */
	private int selectWidth(Option o) {
		int w = 0;
		for (int i = 0; i <= o.max(); i++) w = Math.max(w, Ui.width(font, o.displayChoice(i), Ui.SMALL));
		return w + 30;
	}

	/** Auswahl mit Pfeilen links und rechts und der gewählten Möglichkeit in der Mitte. */
	private void select(GuiGraphicsExtractor g, Option o, int x, int y, int w, boolean enabled, boolean hover) {
		int h = 14;
		Ui.box(g, x, y, w, h, 4, hover ? 0xFF161B23 : 0xFF11151B, hover ? Ui.BLUE_BORDER : 0xFF3A4250);
		int arrow = enabled ? (hover ? Ui.TEXT : Ui.TEXT_MUTED) : Ui.TEXT_DIM;
		Ui.draw(g, font, "<", Ui.SEMIBOLD, x + 6, y + 3, arrow);
		Ui.draw(g, font, ">", Ui.SEMIBOLD, x + w - 10, y + 3, arrow);
		Ui.drawCentered(g, font, o.displayChoice(SlayerConfig.choice(o)), Ui.SMALL, x + w / 2, y + 3, enabled ? Ui.TEXT : Ui.TEXT_DIM, false);
	}

	/** Nächste (dir = 1) oder vorherige (dir = -1) Möglichkeit, am Ende geht es wieder von vorn los. */
	private void cycle(Option o, int dir) {
		int count = o.max() + 1;
		SlayerConfig.setInt(o, ((SlayerConfig.choice(o) + dir) % count + count) % count);
	}

	private void step(Option o, int dir) {
		finishEditing();
		SlayerConfig.setInt(o, SlayerConfig.getInt(o) + dir * (shiftDown ? 10 : 1));
	}

	/** Eingetippte Zahl übernehmen (begrenzt auf min…max). */
	private void finishEditing() {
		if (editing == null) return;
		try {
			SlayerConfig.setInt(editing, Integer.parseInt(editText.trim()));
		} catch (NumberFormatException ignored) {}
		editing = null;
	}

	/** Zeile mit Titel, Beschreibung und Knopf rechts. @return y für die nächste Zeile */
	private int actionRow(GuiGraphicsExtractor g, int mx, int my, int cx, int cw, int y, int top, int bottom,
						  String title, String desc, String button, boolean danger, Runnable action) {
		int rowH = 34;
		boolean rowVisible = y + rowH > top && y < bottom;
		boolean hover = rowVisible && Ui.inside(mx, my, cx, Math.max(y - 3, top), cw, rowH) && my < bottom && my >= top;
		Ui.box(g, cx - 2, y - 3, cw + 4, rowH, 4, hover ? Ui.TILE_HOVER : Ui.TILE, hover ? Ui.TILE_BORDER_HOVER : Ui.TILE_BORDER);
		Ui.draw(g, font, title, Ui.REGULAR, cx + 4, y + 2, Ui.TEXT);
		int bw = Ui.width(font, button, Ui.SMALL) + 16;
		int bx = cx + cw - bw - 4;
		Ui.drawClipped(g, font, desc, Ui.SMALL, cx + 4, y + 15, Ui.TEXT_MUTED, bx - cx - 12);
		int fill = danger ? (hover ? 0xFFB83A48 : 0xFF8E2C37) : (hover ? 0xFF3A7BEA : Ui.BLUE);
		int border = danger ? 0xFFD9505F : Ui.BLUE_BORDER;
		Ui.box(g, bx, y + 6, bw, 16, 4, fill, border);
		Ui.drawCentered(g, font, button, Ui.SMALL, bx + bw / 2, y + 10, Ui.TEXT, false);
		if (hover) {
			hotspots.add(new Ui.Hotspot(cx, Math.max(y - 3, top), cw, rowH, action));
			g.requestCursor(CursorTypes.POINTING_HAND);
		}
		return y + rowH + 4;
	}

	private void addHotspot(GuiGraphicsExtractor g, int x, int y, int w, int h, int mx, int my, Runnable action) {
		hotspots.add(new Ui.Hotspot(x, y, w, h, action));
		if (Ui.inside(mx, my, x, y, w, h)) g.requestCursor(CursorTypes.POINTING_HAND);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) {
			shiftDown = event.hasShiftDown();
			boolean wasFocused = searchFocused;
			searchFocused = false;
			Option wasEditing = editing;
			for (Ui.Hotspot h : List.copyOf(hotspots)) {
				if (h.contains(event.x(), event.y())) {
					// Klick woanders hin übernimmt eine angefangene Eingabe
					if (wasEditing != null && editing == wasEditing) finishEditing();
					h.action().run();
					return true;
				}
			}
			finishEditing();
			if (wasFocused) return true;
		} else if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT) {
			for (NumberArea a : List.copyOf(selectAreas)) {
				if (Ui.inside(event.x(), event.y(), a.x(), a.y(), a.w(), a.h())) {
					finishEditing();
					cycle(a.option(), -1);
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
		for (NumberArea a : numberAreas) {
			if (Ui.inside(mx, my, a.x(), a.y(), a.w(), a.h())) {
				finishEditing();
				SlayerConfig.setInt(a.option(), SlayerConfig.getInt(a.option()) + (scrollY > 0 ? 1 : -1) * (hasShiftDown() ? 10 : 1));
				return true;
			}
		}
		scroll = Math.max(0, Math.min(maxScroll, scroll - scrollY * 18));
		return true;
	}

	private boolean hasShiftDown() {
		long window = minecraft.getWindow().handle();
		return GLFW.glfwGetKey(window, GLFW.GLFW_KEY_LEFT_SHIFT) == GLFW.GLFW_PRESS
				|| GLFW.glfwGetKey(window, GLFW.GLFW_KEY_RIGHT_SHIFT) == GLFW.GLFW_PRESS;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (editing != null) {
			switch (event.key()) {
				case GLFW.GLFW_KEY_BACKSPACE -> {
					if (!editText.isEmpty()) editText = editText.substring(0, editText.length() - 1);
				}
				case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> finishEditing();
				case GLFW.GLFW_KEY_ESCAPE -> editing = null;
				default -> {}
			}
			return true;
		}
		if (searchFocused) {
			switch (event.key()) {
				case GLFW.GLFW_KEY_BACKSPACE -> {
					if (!search.isEmpty()) search = search.substring(0, search.length() - 1);
					scroll = 0;
					return true;
				}
				case GLFW.GLFW_KEY_ESCAPE, GLFW.GLFW_KEY_ENTER -> {
					searchFocused = false;
					return true;
				}
				default -> {
					// Andere Tasten (z. B. E für Inventar) sollen das Menü nicht schließen.
					return true;
				}
			}
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (editing != null) {
			String c = event.codepointAsString();
			if (c.matches("\\d") && editText.length() < 4) editText += c;
			return true;
		}
		if (searchFocused && event.isAllowedChatCharacter() && search.length() < 40) {
			search += event.codepointAsString();
			scroll = 0;
			return true;
		}
		return super.charTyped(event);
	}

	@Override
	public void onClose() {
		finishEditing();
		minecraft.gui.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
