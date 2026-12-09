package io.github.virtualplaygroundv1.hypixelslayer.client;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import io.github.virtualplaygroundv1.hypixelslayer.client.gui.SlayerHomeScreen;

/**
 * Knopf "Konfigurieren" in Mod Menu: öffnet die Startseite der Mod. Mod Menu ist optional; ohne Mod Menu wird diese
 * Klasse nie geladen (Einstiegspunkt "modmenu" in fabric.mod.json).
 */
public class ModMenuIntegration implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return SlayerHomeScreen::new;
	}
}
