package io.github.virtualplaygroundv1.hypixelslayer;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class HypixelSlayer implements ModInitializer {
	public static final String MOD_ID = "hypixelslayer";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		// Wird beim Start von Client und Server ausgeführt.
		LOGGER.info("Hypixel Slayer wurde geladen!");
	}
}
