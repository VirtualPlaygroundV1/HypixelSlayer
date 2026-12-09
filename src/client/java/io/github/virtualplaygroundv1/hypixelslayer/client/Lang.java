package io.github.virtualplaygroundv1.hypixelslayer.client;

import net.minecraft.client.Minecraft;

/**
 * Sprache der Mod: Englisch, außer Minecraft ist auf Deutsch gestellt (options.txt: lang:de_de, de_at, de_ch …).
 * Texte stehen direkt im Code als Paar t("Deutsch", "English").
 */
public final class Lang {
	private Lang() {}

	public static boolean german() {
		Minecraft mc = Minecraft.getInstance();
		return mc != null && mc.options != null && mc.options.languageCode != null && mc.options.languageCode.startsWith("de");
	}

	/** Deutscher oder englischer Text, je nach Spielsprache. */
	public static String t(String de, String en) {
		return german() ? de : en;
	}
}
