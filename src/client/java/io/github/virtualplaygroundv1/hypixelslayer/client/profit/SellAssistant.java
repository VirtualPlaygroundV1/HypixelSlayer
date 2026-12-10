package io.github.virtualplaygroundv1.hypixelslayer.client.profit;

import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerOptions;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.Sidebar;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SlayerTracker;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Verkaufs-Assistent: zeigt für Slayer-Drops nur die Verkaufswege, die es für das Item wirklich gibt, und was nach
 * Steuern und Gebühren übrig bleibt:
 * - Bazaar-Items: Sofortverkauf und Verkaufsangebot (nicht ins Auktionshaus)
 * - alle anderen: Auktionshaus (niedrigster BIN)
 * - NPC nur, wenn der Händler das Item kauft; Soulbound-Items nur an den NPC
 * Dazu eine Warnung, wenn der Preis eines Drops im Inventar stark fällt.
 */
public final class SellAssistant {
	private SellAssistant() {}

	/** Bazaar-Steuer beim Verkaufen (ohne Community-Upgrades). */
	public static final double BAZAAR_TAX = 0.0125;
	private static final long HISTORY_KEEP = 25 * 3_600_000L;
	/** Zeitraum der Preiswarnung (Einstellung "Zeitraum", 1 bis 24 Stunden). */
	private static long warnWindow() {
		return SlayerOptions.priceWarningHours() * 3_600_000L;
	}
	private static final double WARN_DROP = 0.15;

	public enum Place {
		BAZAAR_INSTANT("Bazaar Sofortverkauf", "Bazaar instant sell"),
		BAZAAR_OFFER("Bazaar Verkaufsangebot", "Bazaar sell offer"),
		AUCTION("Auktionshaus (BIN)", "Auction house (BIN)"),
		NPC("NPC-Händler", "NPC merchant");

		private final String de, en;

		Place(String de, String en) {
			this.de = de;
			this.en = en;
		}

		public String displayName() {
			return Lang.t(de, en);
		}
	}

	/** Ein Verkaufsweg: Preis vor und nach Abzügen (für die angegebene Menge). */
	public record Option(Place place, double gross, double net) {}

	/** Ein Slayer-Drop im Inventar (zusammengefasst). */
	public record Held(String id, String name, String type, int amount, boolean soulbound, List<Option> options) {
		public Option best() {
			return options.isEmpty() ? null : options.getFirst();
		}
	}

	// ------------------------------------------------------------------ Verkaufswege

	/** Verkaufswege für ein Item, bester zuerst. */
	public static List<Option> options(String id, int amount, boolean soulbound) {
		List<Option> out = new ArrayList<>();
		if (!soulbound) {
			if (SkyblockItems.onBazaar(id)) {
				Double instant = SkyblockItems.bazaarInstantSell(id);
				Double offer = SkyblockItems.bazaarSellOffer(id);
				if (instant != null && instant > 0) out.add(new Option(Place.BAZAAR_INSTANT, instant * amount, instant * amount * (1 - BAZAAR_TAX)));
				if (offer != null && offer > 0) out.add(new Option(Place.BAZAAR_OFFER, offer * amount, offer * amount * (1 - BAZAAR_TAX)));
			} else {
				Long bin = SkyblockItems.lowestBin(id);
				if (bin != null) {
					double gross = bin * (double) amount;
					out.add(new Option(Place.AUCTION, gross, gross - auctionFees(gross)));
				}
			}
		}
		Double npc = SkyblockItems.npcSellPrice(id);
		if (npc != null) out.add(new Option(Place.NPC, npc * amount, npc * amount));
		out.sort((a, b) -> Double.compare(b.net(), a.net()));
		return out;
	}

	/** Auktionshaus-Gebühren: Einstellgebühr 1 % (unter 10M), 2 % (bis 100M), 2,5 % (darüber), plus 1 % beim Abholen über 1M. */
	public static double auctionFees(double price) {
		double listing = price < 10_000_000 ? 0.01 : price < 100_000_000 ? 0.02 : 0.025;
		double claim = price > 1_000_000 ? 0.01 : 0;
		return price * (listing + claim);
	}

	public static boolean isSoulbound(ItemStack stack) {
		ItemLore lore = stack.get(DataComponents.LORE);
		if (lore == null) return false;
		for (Component c : lore.lines()) if (Sidebar.clean(c.getString()).contains("Soulbound")) return true;
		return false;
	}

	/** Alle Slayer-Drops im Inventar, nach Wert sortiert. */
	public static List<Held> inventory() {
		Minecraft mc = Minecraft.getInstance();
		List<Held> out = new ArrayList<>();
		if (mc.player == null) return out;
		Map<String, int[]> counts = new LinkedHashMap<>();
		Map<String, Boolean> soulbound = new HashMap<>();
		Map<String, String> names = new HashMap<>();
		for (ItemStack stack : mc.player.getInventory().getNonEquipmentItems()) {
			String id = SkyblockItems.internalName(stack);
			if (id == null || SlayerProfitTracker.slayerTypeOf(id) == null) continue;
			boolean sb = isSoulbound(stack);
			String key = id + (sb ? "#sb" : "");
			counts.computeIfAbsent(key, k -> new int[1])[0] += stack.getCount();
			soulbound.put(key, sb);
			names.putIfAbsent(key, SkyblockItems.displayName(id));
		}
		for (Map.Entry<String, int[]> e : counts.entrySet()) {
			String key = e.getKey();
			String id = key.endsWith("#sb") ? key.substring(0, key.length() - 3) : key;
			boolean sb = soulbound.get(key);
			out.add(new Held(id, names.get(key), SlayerProfitTracker.slayerTypeOf(id), e.getValue()[0], sb, options(id, e.getValue()[0], sb)));
		}
		out.sort((a, b) -> Double.compare(b.best() != null ? b.best().net() : 0, a.best() != null ? a.best().net() : 0));
		return out;
	}

	// ------------------------------------------------------------------ Tooltip

	/** Verkaufswege unter dem Tooltip eines Slayer-Drops. */
	public static void appendTooltip(ItemStack stack, List<Component> lines) {
		// Im RNG-Meter-Menü bei Maddox gilt eine eigene Einstellung
		boolean rngMenu = Minecraft.getInstance().gui.screen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> s
				&& io.github.virtualplaygroundv1.hypixelslayer.client.slayer.RngMeter.menuType(s) != null;
		if (!SlayerConfig.get(rngMenu ? SlayerOptions.SELL_TOOLTIP_RNG : SlayerOptions.SELL_TOOLTIP)) return;
		String id = SkyblockItems.internalName(stack);
		if (id == null || SlayerProfitTracker.slayerTypeOf(id) == null) return;
		int amount = Math.max(1, stack.getCount());
		boolean sb = isSoulbound(stack);
		List<Option> opts = options(id, amount, sb);
		lines.add(Component.empty());
		lines.add(Component.literal(Lang.t("Verkaufen", "Selling") + (amount > 1 ? " (" + amount + "x)" : ""))
				.withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
				.append(Component.literal(Lang.t(" · nach Steuern", " · after taxes")).withStyle(s -> s.withBold(false).withColor(ChatFormatting.GRAY))));
		if (opts.isEmpty()) {
			lines.add(Component.literal(sb ? Lang.t("Soulbound, kein NPC-Preis", "Soulbound, no NPC price")
					: SkyblockItems.onBazaar(id) || SkyblockItems.binsLoaded()
					? Lang.t("Gerade kein Angebot bekannt", "No offer known right now")
					: Lang.t("Preise werden noch geladen …", "Prices are still loading …")).withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD));
			return;
		}
		for (int i = 0; i < opts.size(); i++) {
			Option o = opts.get(i);
			boolean best = i == 0;
			// Gelb und fett wie bei SkyHanni/Skyblocker; der beste Weg zusätzlich mit grünem Pfeil
			MutableComponent line = Component.literal(best ? "» " : "  ").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD)
					.append(Component.literal(o.place().displayName() + ": ").withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD))
					.append(Component.literal(Format.fixedShort(o.net()) + " Coins").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
			lines.add(line);
		}
		if (sb) lines.add(Component.literal(Lang.t("Soulbound: nur an den NPC", "Soulbound: NPC only")).withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD));
	}

	// ------------------------------------------------------------------ Preiswarnung

	/** Preisverlauf pro Item: {Zeit, bester Stückpreis}. */
	private static final Map<String, Deque<double[]>> history = new HashMap<>();
	private static final Map<String, Long> warnedAt = new HashMap<>();
	private static int ticks = 0;

	/** Jede Minute: bester Stückpreis der Slayer-Drops im Inventar merken und bei starkem Preisabfall warnen. */
	public static void tick() {
		if (++ticks % 1200 != 0 || !SkyblockItems.pricesLoaded()) return;
		long now = System.currentTimeMillis();
		for (Held h : inventory()) {
			if (h.soulbound()) continue;
			List<Option> perOne = options(h.id(), 1, false);
			if (perOne.isEmpty()) continue;
			Option best = perOne.getFirst();
			if (best.place() == Place.NPC) continue; // NPC-Preise ändern sich nicht
			double price = best.net();
			Deque<double[]> d = history.computeIfAbsent(h.id(), k -> new ArrayDeque<>());
			d.addLast(new double[] {now, price});
			while (!d.isEmpty() && now - d.peekFirst()[0] > HISTORY_KEEP) d.pollFirst();

			if (!SlayerConfig.get(SlayerOptions.SELL_PRICE_WARNING)) continue;
			double max = 0;
			for (double[] p : d) if (now - p[0] <= warnWindow()) max = Math.max(max, p[1]);
			Long last = warnedAt.get(h.id());
			if (max > 0 && price < max * (1 - WARN_DROP) && (last == null || now - last > warnWindow())) {
				warnedAt.put(h.id(), now);
				double pct = (1 - price / max) * 100;
				SlayerTracker.chat(Component.literal(Lang.t("Preisabfall: ", "Price drop: ")).withStyle(ChatFormatting.RED, ChatFormatting.BOLD)
						.append(Component.literal(h.name() + String.format(Format.locale(), " −%.0f %% ", pct)).withStyle(s -> s.withBold(false).withColor(ChatFormatting.WHITE)))
						.append(Component.literal("(" + Format.fixedShort(max) + " → " + Format.fixedShort(price) + ", " + best.place().displayName() + "). "
								+ Lang.t("Du hast " + h.amount() + "x im Inventar.", "You have " + h.amount() + "x in your inventory."))
								.withStyle(s -> s.withBold(false).withColor(ChatFormatting.GRAY))));
			}
		}
	}
}
