/*
 * Portiert aus SkyHanni (at.hannibal2.skyhanni.utils.ItemPriceSource), https://github.com/hannibal2/SkyHanni
 * Original code: SkyHanni (https://github.com/SkyHanniStudios/SkyHanni), (c) the SkyHanni contributors, LGPL-2.1.
 * Translated from Kotlin to Java and modified for Hypixel Slayer (2026). This file is licensed under LGPL-2.1.
 */
package io.github.virtualplaygroundv1.hypixelslayer.client.profit;

import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;

/** Preisquelle eines Trackers. sellName = Anzeige im Tracker (aus Sicht des Verkäufers). */
public enum ItemPriceSource {
	BAZAAR_INSTANT_BUY("BZ Sell Offer", "BZ Sell Offer"),
	BAZAAR_INSTANT_SELL("BZ Instant Sell", "BZ Instant Sell"),
	NPC_SELL("NPC-Verkauf", "NPC Sell");

	private final String de, en;

	ItemPriceSource(String de, String en) {
		this.de = de;
		this.en = en;
	}

	public String sellName() {
		return Lang.t(de, en);
	}
}
