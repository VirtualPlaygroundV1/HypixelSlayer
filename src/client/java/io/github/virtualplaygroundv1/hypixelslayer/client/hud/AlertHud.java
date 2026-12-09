package io.github.virtualplaygroundv1.hypixelslayer.client.hud;

import io.github.virtualplaygroundv1.hypixelslayer.client.gui.Ui;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * Zeigt kurze Meldungen in mittelgroßer Schrift in der Bildschirmmitte an
 * (kleiner als ein normaler Minecraft-Titel).
 */
public final class AlertHud {
	private AlertHud() {}

	private static final int FADE_IN = 4;
	private static final int STAY = 50;
	private static final int FADE_OUT = 12;
	/** Abstand zwischen großer Zeile (z. B. "Mob cocooned!") und Unterzeile (z. B. Mob-Name). */
	private static final int SUBTITLE_GAP = 20;
	private static final int SUBTITLE_COLOR = 0xD6DEE8;

	// Farben der Meldungen
	public static final int COLOR_SPAWN_SOON = 0xFFB547; // Bernstein
	public static final int COLOR_SPAWN = 0xFF4D5E;      // Korallrot
	public static final int COLOR_KILL = 0x4ADE80;       // Grün
	public static final int COLOR_COCOON = 0xC77DFF;     // Violett

	/** Wichtige Meldungen (teure Drops, neue Bestzeit) bleiben länger stehen. */
	private static final int STAY_IMPORTANT = 90;
	/** Wartende Meldungen verfallen nach so vielen Ticks (sonst käme z. B. "Boss gespawnt!" viel zu spät). */
	private static final int QUEUE_MAX_AGE = 100;

	private record Alert(String title, String subtitle, int color, boolean important, long createdTick) {}

	private static Alert current;
	private static int ticksLeft;
	private static int total;
	private static long tickCount = 0;
	private static final java.util.ArrayDeque<Alert> queue = new java.util.ArrayDeque<>();

	/** Normale Meldung: ersetzt eine andere normale Meldung sofort, wartet aber, solange eine wichtige angezeigt wird. */
	public static void show(String newTitle, String newSubtitle, int newColor) {
		add(new Alert(newTitle, newSubtitle, newColor & 0xFFFFFF, false, tickCount));
	}

	/**
	 * Wichtige Meldung (teurer Drop, neue Bestzeit): wird nie von einer anderen Meldung verdrängt.
	 * Kommen mehrere gleichzeitig, erscheinen sie nacheinander.
	 */
	public static void showImportant(String newTitle, String newSubtitle, int newColor) {
		add(new Alert(newTitle, newSubtitle, newColor & 0xFFFFFF, true, tickCount));
	}

	private static void add(Alert alert) {
		boolean busy = ticksLeft > 0 && current != null && current.important();
		if (busy) {
			queue.addLast(alert);
		} else {
			display(alert);
		}
	}

	private static void display(Alert alert) {
		current = alert;
		total = FADE_IN + (alert.important() ? STAY_IMPORTANT : STAY) + FADE_OUT;
		ticksLeft = total;
	}

	public static void tick() {
		tickCount++;
		if (ticksLeft > 0) ticksLeft--;
		if (ticksLeft > 0) return;
		// Nächste wartende Meldung, wichtige zuerst; zu alte normale verwerfen
		Alert next = null;
		for (Alert a : queue) if (a.important()) { next = a; break; }
		if (next == null) {
			while (!queue.isEmpty() && tickCount - queue.peekFirst().createdTick() > QUEUE_MAX_AGE) queue.pollFirst();
			next = queue.peekFirst();
		}
		if (next != null) {
			queue.remove(next);
			display(next);
		}
	}

	public static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
		if (ticksLeft <= 0 || current == null) return;
		Minecraft mc = Minecraft.getInstance();
		String title = current.title(), subtitle = current.subtitle();
		int color = current.color();

		float t = ticksLeft - delta.getGameTimeDeltaPartialTick(false);
		float alpha;
		if (t > total - FADE_IN) alpha = (total - t) / FADE_IN;
		else if (t < FADE_OUT) alpha = t / FADE_OUT;
		else alpha = 1f;
		int a = Math.max(8, Math.min(255, (int) (alpha * 255)));

		Font font = mc.font;
		int cx = g.guiWidth() / 2;
		// Die große TTF-Schrift ragt deutlich über ihre y-Position hinaus, daher etwas tiefer ansetzen.
		int y = g.guiHeight() / 2 - 58;

		// Ui.drawCentered wählt automatisch Mod- oder Texturepaket-Schrift
		Ui.drawCentered(g, font, title, Ui.ALERT, cx, y, (a << 24) | color, true);

		if (subtitle != null && !subtitle.isEmpty()) {
			Ui.drawCentered(g, font, subtitle, Ui.ALERT_SUB, cx, y + SUBTITLE_GAP, (a << 24) | SUBTITLE_COLOR, true);
		}
	}
}
