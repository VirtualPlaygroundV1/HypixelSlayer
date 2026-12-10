package io.github.virtualplaygroundv1.hypixelslayer.client.profit;

import io.github.virtualplaygroundv1.hypixelslayer.client.hud.SlayerHud;
import io.github.virtualplaygroundv1.hypixelslayer.client.hud.SlayerHud.Bounds;
import io.github.virtualplaygroundv1.hypixelslayer.client.hud.SlayerHud.Element;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Profit-Tracker bei offenem Inventar oder Menü: wird über dem Bildschirm gezeichnet und ist bedienbar
 * (Items ein-/ausblenden, entfernen, scrollen, Knöpfe, Tooltips).
 */
public final class ProfitTrackerScreenHook {
	private ProfitTrackerScreenHook() {}

	public static void attach(Screen screen) {
		if (!(screen instanceof AbstractContainerScreen<?>)) return;

		ScreenEvents.afterExtract(screen).register((s, g, mx, my, delta) -> {
			Bounds b = bounds(s);
			if (b == null) return;
			g.pose().pushMatrix();
			g.pose().translate(b.x(), b.y());
			g.pose().scale((float) b.scale(), (float) b.scale());
			List<String> tooltip = ProfitTrackerDisplay.draw(g, Minecraft.getInstance().font, false, true,
					(mx - b.x()) / b.scale(), (my - b.y()) / b.scale());
			g.pose().popMatrix();
			if (tooltip != null && !tooltip.isEmpty()) {
				List<Component> lines = new ArrayList<>();
				for (String t : tooltip) lines.add(Component.literal(t));
				g.setComponentTooltipForNextFrame(Minecraft.getInstance().font, lines, mx, my);
			}
		});

		ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> {
			Bounds b = bounds(s);
			if (b != null && b.contains(event.x(), event.y())) {
				boolean used = ProfitTrackerDisplay.click((event.x() - b.x()) / b.scale(), (event.y() - b.y()) / b.scale(),
						// 0 = links, 1 = rechts (Minecraft 26.3 hat die Tasten-Nummern geändert: links = 1, rechts = 3; die Konstanten passen je Version)
						event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT ? 0 : event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT ? 1 : 2, event.hasControlDown(), event.hasShiftDown());
				if (used) return false;
			}
			// Klick in ein Menü: Items kurz nicht zählen (umgeräumt, gekauft …)
			ItemAddManager.onSlotClick();
			return true;
		});

		ScreenMouseEvents.allowMouseScroll(screen).register((s, mx, my, h, v) -> {
			Bounds b = bounds(s);
			if (b == null || !b.contains(mx, my)) return true;
			return !ProfitTrackerDisplay.scroll((mx - b.x()) / b.scale(), (my - b.y()) / b.scale(), v);
		});

		ScreenEvents.remove(screen).register(s -> {
			Minecraft mc = Minecraft.getInstance();
			if (mc.player != null) ItemAddManager.onInventoryClose(mc.player.containerMenu.getCarried());
		});
	}

	private static Bounds bounds(Screen s) {
		if (!Element.PROFIT.enabled()) return null;
		Bounds b = SlayerHud.bounds(Element.PROFIT, Minecraft.getInstance().font, false, true, s.width, s.height);
		return b.w() == 0 ? null : b;
	}
}
