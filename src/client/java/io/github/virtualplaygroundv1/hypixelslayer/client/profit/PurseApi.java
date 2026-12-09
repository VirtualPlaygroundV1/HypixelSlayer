/*
 * Portiert aus SkyHanni (at.hannibal2.skyhanni.data.PurseApi, events.PurseChangeEvent), https://github.com/hannibal2/SkyHanni
 * Original code: SkyHanni (https://github.com/SkyHanniStudios/SkyHanni), (c) the SkyHanni contributors, LGPL-2.1.
 * Translated from Kotlin to Java and modified for Hypixel Slayer (2026). This file is licensed under LGPL-2.1.
 */
package io.github.virtualplaygroundv1.hypixelslayer.client.profit;

import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.Sidebar;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Liest die Purse aus der Seitenleiste und meldet Änderungen mit Ursache. */
public final class PurseApi {
	private PurseApi() {}

	public enum Cause {
		GAIN_MOB_KILL, GAIN_TALISMAN_OF_COINS, GAIN_DICE_ROLL, GAIN_AUCTION_HOUSE, GAIN_UNKNOWN,
		LOSE_SLAYER_QUEST_STARTED, LOSE_DICE_ROLL_COST, LOSE_UNKNOWN
	}

	private static final Pattern COINS = Pattern.compile("^(?:Piggy|Purse): (?<coins>[\\d,.]+)(?: ?\\([+-](?<earned>[\\d,.]+)\\)?|.*)?$");
	private static final Pattern AUCTION_CLAIM = Pattern.compile("^You collected (?<coins>[\\d,]+) coins from selling .+ in an auction!$");

	private record PendingGain(double coins, long until) {}

	private static final List<PendingGain> pendingAuctionHouseGains = new ArrayList<>();
	private static double currentPurse = -1;
	private static long inventoryCloseTime = 0;
	private static boolean screenWasOpen = false;

	public static void onChat(String cleanMessage) {
		Matcher m = AUCTION_CLAIM.matcher(cleanMessage);
		if (m.find()) pendingAuctionHouseGains.add(new PendingGain(parse(m.group("coins")), System.currentTimeMillis() + 5000));
	}

	public static void tick(Minecraft mc) {
		boolean screenOpen = mc.gui.screen() != null;
		if (screenWasOpen && !screenOpen) inventoryCloseTime = System.currentTimeMillis();
		screenWasOpen = screenOpen;

		for (String line : Sidebar.lines()) {
			Matcher m = COINS.matcher(line);
			if (!m.find()) continue;
			double newPurse = parse(m.group("coins"));
			if (currentPurse < 0) {
				// Erster Wert nach dem Start: nur merken
				currentPurse = newPurse;
				return;
			}
			double diff = newPurse - currentPurse;
			if (diff == 0) return;
			currentPurse = newPurse;
			SlayerProfitTracker.onPurseChange(diff, getCause(diff, mc));
			return;
		}
	}

	private static Cause getCause(double diff, Minecraft mc) {
		long now = System.currentTimeMillis();
		if (diff > 0) {
			if (diff == 1.0) return Cause.GAIN_TALISMAN_OF_COINS;
			if (diff == 15_000_000 || diff == 100_000_000) return Cause.GAIN_DICE_ROLL;

			pendingAuctionHouseGains.removeIf(g -> g.until() < now);
			double sum = 0;
			for (Iterator<PendingGain> it = pendingAuctionHouseGains.iterator(); it.hasNext(); ) {
				PendingGain g = it.next();
				if (g.coins() == diff) {
					it.remove();
					return Cause.GAIN_AUCTION_HOUSE;
				}
				sum += g.coins();
			}
			if (!pendingAuctionHouseGains.isEmpty() && sum == diff) {
				pendingAuctionHouseGains.clear();
				return Cause.GAIN_AUCTION_HOUSE;
			}
			if (mc.gui.screen() == null && now - inventoryCloseTime > 2000) return Cause.GAIN_MOB_KILL;
			return Cause.GAIN_UNKNOWN;
		}
		if (now - SlayerQuestApi.questStartTime < 1500) return Cause.LOSE_SLAYER_QUEST_STARTED;
		if (diff == -6_666_666.0 || diff == -666_666.0) return Cause.LOSE_DICE_ROLL_COST;
		return Cause.LOSE_UNKNOWN;
	}

	/** "91.2k", "1,234,567" → Zahl (SkyHanni formatDouble). */
	public static double parse(String s) {
		String t = s.trim().toLowerCase(java.util.Locale.ROOT).replace(",", "");
		double factor = 1;
		if (t.endsWith("k")) factor = 1_000;
		else if (t.endsWith("m")) factor = 1_000_000;
		else if (t.endsWith("b")) factor = 1_000_000_000;
		if (factor > 1) t = t.substring(0, t.length() - 1);
		return Double.parseDouble(t) * factor;
	}
}
