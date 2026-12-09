/*
 * shortFormat portiert aus SkyHanni (at.hannibal2.skyhanni.utils.NumberUtil), https://github.com/hannibal2/SkyHanni
 * Original code: SkyHanni (https://github.com/SkyHanniStudios/SkyHanni), (c) the SkyHanni contributors, LGPL-2.1.
 * Translated from Kotlin to Java and modified for Hypixel Slayer (2026). This file is licensed under LGPL-2.1.
 */
package io.github.virtualplaygroundv1.hypixelslayer.client.profit;

import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;

import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** Zahlen- und Zeitformate des Trackers (deutsch: 1.234,5 · englisch: 1,234.5). */
public final class Format {
	private Format() {}

	private static final TreeMap<Long, String> SUFFIXES = new TreeMap<>(Map.of(
			1_000L, "k", 1_000_000L, "M", 1_000_000_000L, "B", 1_000_000_000_000L, "T"));

	/** Zahlenformat der Spielsprache. */
	public static Locale locale() {
		return Lang.german() ? Locale.GERMAN : Locale.US;
	}

	/** 1234 → "1,2k" bzw. "1.2k" (wie SkyHanni). */
	public static String shortFormat(double input) {
		if (Math.abs(input) < 1) return String.valueOf((long) input);
		long value = (long) input;
		if (value < 0) return "-" + shortFormat(-value);
		if (value < 1000) return String.valueOf(value);
		Map.Entry<Long, String> e = SUFFIXES.floorEntry(value);
		long divideBy = e.getKey();
		String suffix = e.getValue();
		long truncated = value / (divideBy / 10);
		long truncatedAt = suffix.equals("M") ? 1000 : suffix.equals("B") ? 1_000_000 : 100;
		boolean hasDecimal = truncated < truncatedAt && truncated / 10.0 != (double) (truncated / 10);
		String number = hasDecimal ? String.valueOf(truncated / 10.0) : String.valueOf(truncated / 10);
		if (Lang.german()) number = number.replace('.', ',');
		return number + suffix;
	}

	/**
	 * Kurzform mit fester Anzahl Nachkommastellen, damit sich das Format nicht ständig ändert:
	 * 950 → "950", 12345 → "12,3k", 4520000 → "4,52M", 1200000000 → "1,20B".
	 */
	public static String fixedShort(double value) {
		double a = Math.abs(value);
		String sign = value < 0 ? "-" : "";
		Locale l = locale();
		if (a < 1_000) return sign + String.format(l, "%.0f", a);
		if (a < 1_000_000) return sign + String.format(l, "%.1fk", a / 1_000);
		if (a < 1_000_000_000) return sign + String.format(l, "%.2fM", a / 1_000_000);
		return sign + String.format(l, "%.2fB", a / 1_000_000_000);
	}

	/** 1234567 → "1.234.567" bzw. "1,234,567". */
	public static String separators(double value) {
		return String.format(locale(), "%,d", Math.round(value));
	}

	/** Dauer in ms → "1h 2m 3s". */
	public static String time(long millis) {
		long s = millis / 1000;
		long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
		if (h > 0) return h + "h " + m + "m " + sec + "s";
		if (m > 0) return m + "m " + sec + "s";
		return sec + "s";
	}

	/** "Coin" / "Coins". */
	public static String coins(double amount) {
		return Math.abs(Math.round(amount)) == 1 ? "Coin" : "Coins";
	}
}
