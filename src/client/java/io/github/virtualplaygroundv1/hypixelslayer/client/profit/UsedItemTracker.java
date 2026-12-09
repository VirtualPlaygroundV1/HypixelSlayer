package io.github.virtualplaygroundv1.hypixelslayer.client.profit;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

import java.util.Map;

/**
 * Erkennt verbrauchte Items, deren Wert vom Profit abgezogen wird (Vorgehen wie im Diana-Tracker von SBO):
 * Mit dem Item in der Hand geklickt (benutzen oder angreifen) → Anzahl im Inventar merken.
 * Ist sie innerhalb von 1,5 s gesunken, ohne dass ein Menü offen war oder etwas gedroppt wurde, gilt die Differenz als verbraucht.
 *
 * Approach based on the Diana tracker of SBO (SkyblockOverhaul), https://github.com/SkyblockOverhaul/SBO,
 * (c) the SBO contributors, Apache-2.0. The code here is our own implementation.
 */
public final class UsedItemTracker {
	private UsedItemTracker() {}

	/** Verbrauchs-Items: NEU-Name → Kurzname für die Anzeige. */
	public static final Map<String, String> ITEMS = Map.of(
			"FAKE_SHURIKEN", "Shuriken",
			"REHEATED_GUMMY_POLAR_BEAR", "Gummy Polar Bear");

	/** Über das Inventar erkannt (kein Chat-Hinweis beim Werfen). */
	private static final java.util.Set<String> INVENTORY_TRACKED = java.util.Set.of("FAKE_SHURIKEN");

	private static final long USE_WINDOW = 1_500_000_000L;

	/** Gummy Polar Bear: Hypixel meldet "You ate a Re-heated Gummy Polar Bear!" – das ist genauer als die Inventar-Zählung. */
	public static void onChat(String cleanMessage) {
		if (cleanMessage.equals("You ate a Re-heated Gummy Polar Bear!")) {
			SlayerProfitTracker.onItemUsed("REHEATED_GUMMY_POLAR_BEAR", 1);
		}
	}

	private static String watched = null;
	private static int count = -1;
	private static long clickAt = 0;
	private static long dropAt = 0;

	public static void tick(Minecraft mc) {
		long now = System.nanoTime();
		if (mc.options.keyDrop.isDown()) dropAt = now;

		boolean click = mc.gui.screen() == null && (mc.options.keyUse.isDown() || mc.options.keyAttack.isDown());
		if (click) {
			String inHand = SkyblockItems.internalName(mc.player.getMainHandItem());
			if (inHand != null && INVENTORY_TRACKED.contains(inHand)) {
				// Vor dem Verbrauch zählen (der Server nimmt das Item erst etwas später weg)
				if (!inHand.equals(watched)) {
					watched = inHand;
					count = count(mc, inHand);
				}
				clickAt = now;
			}
		}

		if (watched == null) return;
		if (now - clickAt > USE_WINDOW) {
			watched = null;
			count = -1;
			return;
		}
		int current = count(mc, watched);
		int used = count - current;
		boolean moved = mc.gui.screen() != null || now - dropAt <= USE_WINDOW;
		if (used > 0 && !moved) SlayerProfitTracker.onItemUsed(watched, used);
		count = current;
	}

	private static int count(Minecraft mc, String id) {
		int n = 0;
		for (ItemStack stack : mc.player.getInventory().getNonEquipmentItems()) {
			if (id.equals(SkyblockItems.internalName(stack))) n += stack.getCount();
		}
		return n;
	}
}
