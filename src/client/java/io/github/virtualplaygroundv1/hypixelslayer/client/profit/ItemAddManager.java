/*
 * Portiert aus SkyHanni (at.hannibal2.skyhanni.data.ItemAddManager, OwnInventoryData, SackApi),
 * https://github.com/hannibal2/SkyHanni
 * Original code: SkyHanni (https://github.com/SkyHanniStudios/SkyHanni), (c) the SkyHanni contributors, LGPL-2.1.
 * Translated from Kotlin to Java and modified for Hypixel Slayer (2026). This file is licensed under LGPL-2.1.
 */
package io.github.virtualplaygroundv1.hypixelslayer.client.profit;

import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.Sidebar;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Meldet neue Items: aufgehoben ins Inventar (Vergleich zweier Inventar-Stände) oder in die Sacks gegangen
 * (Hover-Text der "[Sacks]"-Nachricht).
 */
public final class ItemAddManager {
	private ItemAddManager() {}

	public enum Source { ITEM_ADD, SACKS, COMMAND }

	private static final Pattern SACK_CHANGE = Pattern.compile(" *(?<delta>[+-][\\d,]+) (?<item>.+) \\((?<sacks>.+)\\)");
	private static final Pattern SACK_TO_INVENTORY = Pattern.compile("Moved \\d* (?<name>.*) from your Sacks to your inventory\\.");

	// ---------- Inventar (OwnInventoryData)
	private record Snapshot(Map<String, Integer> inventory, Map<String, Integer> armor) {
		boolean isEmpty() {
			return inventory.isEmpty() && armor.isEmpty();
		}
	}

	private record IgnoredItem(Predicate<String> condition, long until) {}

	private static Snapshot snapshot = new Snapshot(Map.of(), Map.of());
	private static final List<IgnoredItem> ignored = new ArrayList<>();
	private static ClientLevel lastLevel = null;
	private static long lastWorldSwitch = 0;

	// ---------- Sacks
	private static boolean inSackInventory = false;
	private static long lastSackInventoryLeave = 0;

	public static void tick(Minecraft mc) {
		if (mc.player == null || mc.level == null) return;
		if (mc.level != lastLevel) {
			lastLevel = mc.level;
			lastWorldSwitch = System.currentTimeMillis();
			snapshot = new Snapshot(Map.of(), Map.of());
		}

		// Sack-Menü offen? (SkyHanni: Inventarname enthält "Sack")
		boolean sackOpen = mc.gui.screen() != null && mc.gui.screen().getTitle().getString().contains("Sack");
		if (inSackInventory && !sackOpen) lastSackInventoryLeave = System.currentTimeMillis();
		inSackInventory = sackOpen;

		Snapshot current = currentItems(mc);
		if (snapshot.isEmpty()) {
			snapshot = current;
			return;
		}
		if (mc.options.keyDrop.isDown()) lastDropKey = System.currentTimeMillis();
		rememberRemovedItems(mc, snapshot, current);
		for (Map.Entry<String, Integer> e : calculateAddedItems(snapshot, current).entrySet()) {
			addItem(e.getKey(), e.getValue());
		}
		snapshot = current;
	}

	// ---------- Weggelegte Items (eigene Erweiterung)
	/**
	 * Items, die das Inventar verlassen haben, während ein Menü offen war (Kiste, Ender Chest, Storage, eigenes Inventar)
	 * oder per Q weggeworfen wurden. Kommen sie zurück (wieder aufgesammelt, aus der Kiste genommen), zählen sie nicht neu.
	 */
	private record Removed(String id, int amount, long at) {}

	private static final List<Removed> removed = new ArrayList<>();
	private static final long REMOVED_KEEP = 30 * 60_000L;
	private static long lastDropKey = 0;

	private static void rememberRemovedItems(Minecraft mc, Snapshot old, Snapshot now) {
		long t = System.currentTimeMillis();
		boolean moved = mc.gui.screen() != null || t - lastDropKey < 1500;
		if (!moved) return;
		for (Map.Entry<String, Integer> e : old.inventory().entrySet()) {
			int diff = e.getValue() - now.inventory().getOrDefault(e.getKey(), 0);
			// Angelegte Rüstung ist kein Weglegen
			int armorAdded = Math.max(0, now.armor().getOrDefault(e.getKey(), 0) - old.armor().getOrDefault(e.getKey(), 0));
			int amount = diff - armorAdded;
			if (amount > 0) {
				removed.add(new Removed(e.getKey(), amount, t));
				SlayerQuestApi.debug("Weggelegt gemerkt: " + amount + "x " + e.getKey());
			}
		}
	}

	/** Zieht zurückgekehrte Items ab. @return die Menge, die wirklich neu ist */
	private static int subtractReturned(String id, int amount) {
		long t = System.currentTimeMillis();
		removed.removeIf(r -> t - r.at() > REMOVED_KEEP);
		int left = amount;
		for (int i = 0; i < removed.size() && left > 0; i++) {
			Removed r = removed.get(i);
			if (!r.id().equals(id)) continue;
			int use = Math.min(left, r.amount());
			left -= use;
			if (use == r.amount()) removed.remove(i--);
			else removed.set(i, new Removed(r.id(), r.amount() - use, r.at()));
		}
		if (left < amount) SlayerQuestApi.debug("Zurückgekehrt, nicht gezählt: " + (amount - left) + "x " + id);
		return left;
	}

	private static Snapshot currentItems(Minecraft mc) {
		Map<String, Integer> inv = new HashMap<>();
		for (ItemStack stack : mc.player.getInventory().getNonEquipmentItems()) {
			String id = SkyblockItems.internalName(stack);
			if (id != null) inv.merge(id, stack.getCount(), Integer::sum);
		}
		Map<String, Integer> armor = new HashMap<>();
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			ItemStack stack = mc.player.getItemBySlot(slot);
			String id = SkyblockItems.internalName(stack);
			if (id != null) armor.merge(id, stack.getCount(), Integer::sum);
		}
		return new Snapshot(inv, armor);
	}

	private static Map<String, Integer> calculateAddedItems(Snapshot old, Snapshot now) {
		Map<String, Integer> added = new HashMap<>();
		for (Map.Entry<String, Integer> e : now.inventory().entrySet()) {
			int diff = e.getValue() - old.inventory().getOrDefault(e.getKey(), 0);
			if (diff <= 0) continue;
			// Rüstung ausgezogen zählt nicht als neues Item
			int armorRemoved = Math.max(0, old.armor().getOrDefault(e.getKey(), 0) - now.armor().getOrDefault(e.getKey(), 0));
			int amount = diff - armorRemoved;
			if (amount > 0) added.put(e.getKey(), amount);
		}
		return added;
	}

	private static void addItem(String id, int amount) {
		long now = System.currentTimeMillis();
		// Zuerst zurückgekehrte Items verrechnen (auch beim Umsortieren mit der Maus, damit nichts im Speicher hängen bleibt)
		amount = subtractReturned(id, amount);
		if (amount <= 0) return;
		if (now - lastWorldSwitch < 3000) return;
		ignored.removeIf(i -> i.until() < now);
		for (IgnoredItem i : ignored) if (i.condition().test(id)) return;
		if (id.startsWith("MAP-")) return;
		SlayerProfitTracker.onItemAdd(id, amount, Source.ITEM_ADD);
	}

	/** Klick in ein Menü: kurz nichts zählen (Items umgeräumt, gekauft usw.). */
	public static void onSlotClick() {
		ignore(500, id -> true);
	}

	/** Menü geschlossen: Item am Mauszeiger wandert zurück ins Inventar. */
	public static void onInventoryClose(ItemStack carried) {
		String id = SkyblockItems.internalName(carried);
		if (id != null) ignore(500, id::equals);
	}

	private static void ignore(long millis, Predicate<String> condition) {
		ignored.add(new IgnoredItem(condition, System.currentTimeMillis() + millis));
	}

	// ------------------------------------------------------------------ Chat (Sacks)

	public static void onChat(Component message) {
		String clean = Sidebar.clean(message.getString());

		Matcher moved = SACK_TO_INVENTORY.matcher(clean);
		if (moved.find()) {
			String name = moved.group("name");
			ignore(500, id -> SkyblockItems.displayName(id).contains(name));
			return;
		}

		if (!clean.startsWith("[Sacks]")) return;
		String addText = "", removeText = "";
		for (Component sibling : message.toFlatList()) {
			if (!(sibling.getStyle().getHoverEvent() instanceof HoverEvent.ShowText(Component hover))) continue;
			String text = Sidebar.cleanKeepLines(hover.getString());
			if (addText.isEmpty() && text.startsWith("Added")) addText = text;
			if (removeText.isEmpty() && text.startsWith("Removed")) removeText = text;
		}
		String changeText = addText + "\n" + removeText;
		if (changeText.isBlank()) return;
		long now = System.currentTimeMillis();
		if (inSackInventory || now - lastSackInventoryLeave < 10_000) return;

		Matcher m = SACK_CHANGE.matcher(changeText);
		while (m.find()) {
			int delta;
			try {
				delta = Integer.parseInt(m.group("delta").replace(",", "").replace("+", ""));
			} catch (NumberFormatException e) {
				continue;
			}
			if (delta <= 0) continue;
			String name = m.group("item").trim();
			String id = SkyblockItems.fromItemName(name);
			if (id == null) {
				SlayerQuestApi.debug("Unbekanntes Sack-Item: '" + name + "'");
				continue;
			}
			SkyblockItems.rememberName(id, name);
			SlayerProfitTracker.onItemAdd(id, delta, Source.SACKS);
		}
	}
}
