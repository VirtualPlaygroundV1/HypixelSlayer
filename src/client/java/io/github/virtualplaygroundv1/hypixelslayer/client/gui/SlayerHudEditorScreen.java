package io.github.virtualplaygroundv1.hypixelslayer.client.gui;

import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig;
import io.github.virtualplaygroundv1.hypixelslayer.client.hud.SlayerHud;
import io.github.virtualplaygroundv1.hypixelslayer.client.hud.SlayerHud.Bounds;
import io.github.virtualplaygroundv1.hypixelslayer.client.hud.SlayerHud.Element;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * Overlay-Editor: Anzeigen mit der Maus verschieben, mit dem Mausrad vergrößern,
 * mit Rechtsklick auf die Standardposition zurücksetzen.
 */
public class SlayerHudEditorScreen extends Screen {
	private static final int SNAP = 6;
	private static final int EDGE = 4;

	private final Screen parent;
	private Element dragging = null;
	private double dragOffX, dragOffY;
	/** Hilfslinien, an denen gerade eingerastet wurde (Bildschirmmitte). */
	private boolean snappedCenterX, snappedCenterY;

	public SlayerHudEditorScreen(Screen parent) {
		super(Component.literal("Overlays verschieben"));
		this.parent = parent;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float partialTick) {
		// Spielwelt sichtbar lassen, nur leicht abdunkeln
		g.fill(0, 0, width, height, 0x60000000);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float partialTick) {
		super.extractRenderState(g, mx, my, partialTick);

		if (dragging != null) {
			if (snappedCenterX) g.fill(width / 2, 0, width / 2 + 1, height, 0x8079C6DC);
			if (snappedCenterY) g.fill(0, height / 2, width, height / 2 + 1, 0x8079C6DC);
		}

		boolean anyEnabled = false;
		Element hovered = elementAt(mx, my);
		for (Element e : Element.values()) {
			if (!e.enabled()) continue;
			anyEnabled = true;
			Bounds b = SlayerHud.draw(g, font, e, true, width, height);
			if (b.w() == 0) continue;

			boolean active = e == dragging || (dragging == null && e == hovered);
			outline(g, b.x() - 1, b.y() - 1, b.w() + 2, b.h() + 2, active ? Ui.CYAN : 0x60FFFFFF);

			// Beschriftung über dem Kasten (oder darunter, wenn oben kein Platz ist)
			String label = e.displayName + "  " + String.format(Locale.GERMAN, "%.0f %%", b.scale() * 100);
			int ly = b.y() >= 12 ? b.y() - 11 : b.y() + b.h() + 3;
			Ui.draw(g, font, label, Ui.SMALL, b.x(), ly, active ? Ui.CYAN : Ui.TEXT_MUTED, true);
		}
		if (hovered != null && dragging == null) g.requestCursor(CursorTypes.POINTING_HAND);
		if (dragging != null) g.requestCursor(CursorTypes.RESIZE_ALL);

		// Hilfetext in der Mitte (beim Ziehen ausgeblendet)
		if (dragging == null) {
			int cy = height / 2 - 10;
			if (!anyEnabled) {
				Ui.drawCentered(g, font, Lang.t("Alle Anzeigen sind ausgeschaltet.", "All overlays are turned off."), Ui.SEMIBOLD, width / 2, cy - 14, Ui.TEXT, true);
				Ui.drawCentered(g, font, Lang.t("Schalte sie unter Einstellungen → HUD ein.", "Turn them on in Settings → HUD."),
						Ui.REGULAR, width / 2, cy, Ui.TEXT_MUTED, true);
			} else {
				Ui.drawCentered(g, font, Lang.t("Overlays verschieben", "Move Overlays"), Ui.SEMIBOLD, width / 2, cy - 14, Ui.TEXT, true);
				Ui.drawCentered(g, font, Lang.t("Ziehen: verschieben  ·  Mausrad: Größe  ·  Rechtsklick: zurücksetzen  ·  Esc: fertig",
								"Drag: move  ·  Scroll: size  ·  Right-click: reset  ·  Esc: done"),
						Ui.SMALL, width / 2, cy, Ui.TEXT_MUTED, true);
			}
		}
	}

	private static void outline(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
		g.fill(x, y, x + w, y + 1, color);
		g.fill(x, y + h - 1, x + w, y + h, color);
		g.fill(x, y + 1, x + 1, y + h - 1, color);
		g.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
	}

	/** Die oberste Anzeige unter der Maus, oder null. */
	private Element elementAt(double mx, double my) {
		Element[] all = Element.values();
		for (int i = all.length - 1; i >= 0; i--) {
			Element e = all[i];
			if (!e.enabled()) continue;
			Bounds b = SlayerHud.bounds(e, font, true, width, height);
			if (b.w() > 0 && b.contains(mx, my)) return e;
		}
		return null;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		Element e = elementAt(event.x(), event.y());
		if (e != null) {
			if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) {
				Bounds b = SlayerHud.bounds(e, font, true, width, height);
				dragging = e;
				dragOffX = event.x() - b.x();
				dragOffY = event.y() - b.y();
				return true;
			}
			if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT) {
				SlayerHud.resetPosition(e);
				SlayerConfig.save();
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (dragging == null) return super.mouseDragged(event, dx, dy);
		Bounds b = SlayerHud.bounds(dragging, font, true, width, height);
		int x = (int) Math.round(event.x() - dragOffX);
		int y = (int) Math.round(event.y() - dragOffY);

		// An Rändern und an der Bildschirmmitte einrasten
		snappedCenterX = Math.abs(x + b.w() / 2 - width / 2) < SNAP;
		snappedCenterY = Math.abs(y + b.h() / 2 - height / 2) < SNAP;
		if (snappedCenterX) x = width / 2 - b.w() / 2;
		else if (Math.abs(x - EDGE) < SNAP) x = EDGE;
		else if (Math.abs(x + b.w() - (width - EDGE)) < SNAP) x = width - EDGE - b.w();
		if (snappedCenterY) y = height / 2 - b.h() / 2;
		else if (Math.abs(y - EDGE) < SNAP) y = EDGE;
		else if (Math.abs(y + b.h() - (height - EDGE)) < SNAP) y = height - EDGE - b.h();

		x = Math.max(0, Math.min(width - b.w(), x));
		y = Math.max(0, Math.min(height - b.h(), y));
		SlayerHud.setPosition(dragging, x, y, width, height);
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (dragging != null && event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) {
			dragging = null;
			snappedCenterX = snappedCenterY = false;
			SlayerConfig.save();
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
		Element e = dragging != null ? dragging : elementAt(mx, my);
		if (e == null || scrollY == 0) return false;
		// Position festhalten, damit der Kasten nicht springt (auch wenn er bisher an der Standardposition stand)
		Bounds b = SlayerHud.bounds(e, font, true, width, height);
		SlayerHud.setPosition(e, b.x(), b.y(), width, height);
		SlayerHud.setScale(e, SlayerHud.scale(e) + (scrollY > 0 ? 0.1 : -0.1));
		SlayerConfig.save();
		return true;
	}

	@Override
	public void onClose() {
		SlayerConfig.save();
		minecraft.gui.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
