package io.github.virtualplaygroundv1.hypixelslayer.client.gui;

import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerOptions;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;

/**
 * Gemeinsames Design (Farben, Schriften, Zeichenhilfen) für alle Menüs der Mod.
 * Dunkles, flaches Design mit abgerundeten Ecken und Cyan/Blau als Akzentfarben.
 *
 * Design: The look of the menus, HUD and alerts is modeled on SBO (SkyblockOverhaul),
 * https://github.com/SkyblockOverhaul/SBO, (c) the SBO contributors, Apache-2.0. The code here is our own implementation.
 */
public final class Ui {
	private Ui() {}

	// ---------- Schriften ----------
	/**
	 * Eine Schriftstufe: die Inter-Variante der Mod (assets/hypixelslayer/font) und der Vergrößerungsfaktor,
	 * mit dem die Texturepaket-Schrift (minecraft:default, 8 px hoch) stattdessen gezeichnet wird.
	 */
	public record TextStyle(FontDescription inter, float packScale) {}

	public static final TextStyle REGULAR = new TextStyle(font("regular"), 1f);
	public static final TextStyle SMALL = new TextStyle(font("small"), 1f);
	public static final TextStyle SEMIBOLD = new TextStyle(font("semibold"), 1f);
	public static final TextStyle HEADING = new TextStyle(font("heading"), 1.5f);
	public static final TextStyle TITLE = new TextStyle(font("title"), 2f);
	/** Große Schrift für die Bildschirm-Meldungen (Boss gespawnt usw.). */
	public static final TextStyle ALERT = new TextStyle(font("alert"), 2.5f);
	public static final TextStyle ALERT_SUB = new TextStyle(font("alert_sub"), 1f);

	/** true = Schrift aus dem Texturepaket des Spielers statt der Mod-Schrift. */
	public static boolean packFont() {
		return SlayerConfig.get(SlayerOptions.PACK_FONT);
	}

	// ---------- Farben (ARGB) ----------
	public static final int PANEL = 0xFF0D1015;
	public static final int PANEL_BORDER = 0xFF2A313D;
	public static final int HEADER_TOP = 0xFF16273F;
	public static final int HEADER_BOTTOM = 0xFF0F1622;
	public static final int SIDEBAR = 0xFF0F1218;

	public static final int TILE = 0xFF12161D;
	public static final int TILE_HOVER = 0xFF181D26;
	public static final int TILE_BORDER = 0xFF262D38;
	public static final int TILE_BORDER_HOVER = 0xFF3A4352;
	public static final int TILE_ACTIVE = 0xFF14223A;
	public static final int TILE_ACTIVE_HOVER = 0xFF182A48;
	public static final int TILE_ACTIVE_BORDER = 0xFF2D4F84;

	public static final int ICON_BG = 0xFF1A202A;
	public static final int ICON_BORDER = 0xFF2C3442;

	public static final int TEXT = 0xFFF0F3F6;
	public static final int TEXT_MUTED = 0xFF9AA4B2;
	public static final int TEXT_DIM = 0xFF5F6875;
	public static final int CYAN = 0xFF79C6DC;
	public static final int BLUE = 0xFF2F6FE0;
	public static final int BLUE_BORDER = 0xFF4A86F0;

	public static final int TOGGLE_OFF = 0xFF1A1E25;
	public static final int TOGGLE_OFF_BORDER = 0xFF3B424D;
	public static final int KNOB = 0xFFF5F7FA;

	private static FontDescription font(String name) {
		return new FontDescription.Resource(Identifier.fromNamespaceAndPath("hypixelslayer", name));
	}

	// ---------- Text ----------
	/** Text in der gewählten Schrift (Mod-Schrift oder Texturepaket-Schrift), ohne Vergrößerung. */
	public static Component text(String s, TextStyle style) {
		if (packFont()) return Component.literal(s);
		return Component.literal(s).withStyle(st -> st.withFont(style.inter()));
	}

	/** Breite inklusive Vergrößerung der Texturepaket-Schrift. */
	public static int width(Font font, String s, TextStyle style) {
		int w = font.width(text(s, style));
		return packFont() ? Math.round(w * style.packScale()) : w;
	}

	public static void draw(GuiGraphicsExtractor g, Font font, String s, TextStyle style, int x, int y, int color) {
		draw(g, font, s, style, x, y, color, false);
	}

	public static void draw(GuiGraphicsExtractor g, Font font, String s, TextStyle style, int x, int y, int color, boolean shadow) {
		Component c = text(s, style);
		float k = style.packScale();
		if (packFont() && k != 1f) {
			// Grundlinie an die Mod-Schrift angleichen: beide sitzen bei y + 7, vergrößert wächst der Text nach oben
			g.pose().pushMatrix();
			g.pose().translate(x, y + 7f * (1f - k));
			g.pose().scale(k, k);
			g.text(font, c, 0, 0, color, shadow);
			g.pose().popMatrix();
		} else {
			g.text(font, c, x, y, color, shadow);
		}
	}

	/** Zeichnet Text horizontal zentriert um cx. */
	public static void drawCentered(GuiGraphicsExtractor g, Font font, String s, TextStyle style, int cx, int y, int color, boolean shadow) {
		draw(g, font, s, style, cx - width(font, s, style) / 2, y, color, shadow);
	}

	/** Zeichnet Text und kürzt ihn mit "…", falls er breiter als maxWidth ist. */
	public static void drawClipped(GuiGraphicsExtractor g, Font font, String s, TextStyle style, int x, int y, int color, int maxWidth) {
		if (width(font, s, style) > maxWidth) {
			String cut = s;
			while (!cut.isEmpty() && width(font, cut + "…", style) > maxWidth) {
				cut = cut.substring(0, cut.length() - 1);
			}
			s = cut.stripTrailing() + "…";
		}
		draw(g, font, s, style, x, y, color);
	}

	/** Bricht Text an Leerzeichen um, sodass jede Zeile höchstens maxWidth breit ist. */
	public static java.util.List<String> wrap(Font font, String s, TextStyle style, int maxWidth) {
		java.util.List<String> lines = new java.util.ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : s.split(" ")) {
			String candidate = line.isEmpty() ? word : line + " " + word;
			if (!line.isEmpty() && width(font, candidate, style) > maxWidth) {
				lines.add(line.toString());
				line = new StringBuilder(word);
			} else {
				line = new StringBuilder(candidate);
			}
		}
		if (!line.isEmpty()) lines.add(line.toString());
		return lines;
	}

	/** Text mit zusätzlichem Zeichenabstand (für die Großbuchstaben-Überschriften). */
	public static int drawSpaced(GuiGraphicsExtractor g, Font font, String s, TextStyle style, int x, int y, int color, int spacing) {
		int cx = x;
		for (int i = 0; i < s.length(); i++) {
			String ch = String.valueOf(s.charAt(i));
			draw(g, font, ch, style, cx, y, color);
			cx += width(font, ch, style) + spacing;
		}
		return cx - x;
	}

	/**
	 * Umschalter mit zwei beschrifteten Hälften (z. B. "Mod-Schrift | Texturepaket").
	 * @return die Gesamtbreite
	 */
	public static int segmentWidth(Font font, String left, String right) {
		return Math.max(width(font, left, SMALL), width(font, right, SMALL)) * 2 + 24;
	}

	public static void segmented(GuiGraphicsExtractor g, Font font, int x, int y, String left, String right, boolean rightSelected, boolean hover) {
		int w = segmentWidth(font, left, right);
		int half = w / 2;
		int h = 14;
		box(g, x, y, w, h, 4, hover ? 0xFF161B23 : 0xFF11151B, hover ? 0xFF4A5363 : 0xFF3A4250);
		int sx = rightSelected ? x + half : x + 1;
		fillRounded(g, sx + 1, y + 2, half - 2, h - 4, 3, BLUE);
		drawCentered(g, font, left, SMALL, x + half / 2, y + 3, rightSelected ? TEXT_MUTED : TEXT, false);
		drawCentered(g, font, right, SMALL, x + half + half / 2, y + 3, rightSelected ? TEXT : TEXT_MUTED, false);
	}

	// ---------- Formen ----------
	/** Gefülltes Rechteck mit abgerundeten Ecken. */
	public static void fillRounded(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color) {
		if (w <= 0 || h <= 0) return;
		r = Math.min(r, Math.min(w, h) / 2);
		if (r <= 0) {
			g.fill(x, y, x + w, y + h, color);
			return;
		}
		for (int i = 0; i < r; i++) {
			int inset = cornerInset(r, i);
			g.fill(x + inset, y + i, x + w - inset, y + i + 1, color);
			g.fill(x + inset, y + h - i - 1, x + w - inset, y + h - i, color);
		}
		g.fill(x, y + r, x + w, y + h - r, color);
	}

	/** Nur die oberen Ecken abgerundet (für Kopfbereiche). */
	public static void fillRoundedTop(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color) {
		r = Math.min(r, Math.min(w, h));
		for (int i = 0; i < r; i++) {
			int inset = cornerInset(r, i);
			g.fill(x + inset, y + i, x + w - inset, y + i + 1, color);
		}
		g.fill(x, y + r, x + w, y + h, color);
	}

	private static int cornerInset(int r, int row) {
		double dy = r - row - 0.5;
		return (int) Math.round(r - Math.sqrt(Math.max(0, r * r - dy * dy)));
	}

	/** Abgerundete Box mit 1px Rahmen. */
	public static void box(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int fill, int border) {
		fillRounded(g, x, y, w, h, r, border);
		fillRounded(g, x + 1, y + 1, w - 2, h - 2, Math.max(0, r - 1), fill);
	}

	/** Kleine "Pille" mit Text, z. B. für Versionsangaben. Gibt die Breite zurück. */
	public static int pill(GuiGraphicsExtractor g, Font font, String s, int x, int y, int fill, int border, int textColor) {
		int w = width(font, s, SMALL) + 12;
		box(g, x, y, w, 13, 4, fill, border);
		draw(g, font, s, SMALL, x + 6, y + 3, textColor);
		return w;
	}

	/** Ein/Aus-Schalter. */
	public static void toggle(GuiGraphicsExtractor g, int x, int y, boolean on, boolean hover) {
		int w = 22, h = 12;
		if (on) {
			box(g, x, y, w, h, 6, hover ? 0xFF3A7BEA : BLUE, BLUE_BORDER);
			fillRounded(g, x + w - 10, y + 2, 8, 8, 4, KNOB);
		} else {
			box(g, x, y, w, h, 6, hover ? 0xFF222731 : TOGGLE_OFF, TOGGLE_OFF_BORDER);
			fillRounded(g, x + 2, y + 2, 8, 8, 4, KNOB);
		}
	}

	public static boolean inside(double mx, double my, int x, int y, int w, int h) {
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	/** Klickbarer Bereich, wird jedes Bild neu aufgebaut. */
	public record Hotspot(int x, int y, int w, int h, Runnable action) {
		public boolean contains(double mx, double my) {
			return inside(mx, my, x, y, w, h);
		}
	}
}
