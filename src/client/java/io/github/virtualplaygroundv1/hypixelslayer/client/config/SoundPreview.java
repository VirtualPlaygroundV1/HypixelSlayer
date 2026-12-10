package io.github.virtualplaygroundv1.hypixelslayer.client.config;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/**
 * Probe-Abspielen der Töne in den Einstellungen (▶-Knopf neben dem Schalter).
 * Gleiche Töne und Tonhöhen wie im Spiel, damit man sie dort wiedererkennt.
 */
public final class SoundPreview {
	private SoundPreview() {}

	/** true, wenn diese Einstellung einen Ton hat, den man anhören kann. */
	public static boolean has(SlayerConfig.Option o) {
		return o == SlayerOptions.SOUND_SPAWN_SOON || o == SlayerOptions.SOUND_SPAWN || o == SlayerOptions.SOUND_KILL
				|| o == SlayerOptions.SOUND_COCOON || o == SlayerOptions.KILL_PB_SOUND || o == SlayerOptions.BH_SOUND
				|| o == SlayerOptions.RARE_DROP_SOUND || o == SlayerOptions.BANK_WARN_SOUND || o == SlayerOptions.SOUND_BUFF || o == SlayerOptions.SOUND_GOAL;
	}

	public static void play(SlayerConfig.Option o) {
		if (o == SlayerOptions.SOUND_SPAWN_SOON) play(SoundEvents.NOTE_BLOCK_PLING, 1.0f);
		else if (o == SlayerOptions.SOUND_SPAWN) play(SoundEvents.NOTE_BLOCK_PLING, 1.6f);
		else if (o == SlayerOptions.SOUND_KILL) play(SoundEvents.NOTE_BLOCK_PLING, 2.0f);
		else if (o == SlayerOptions.SOUND_COCOON) play(SoundEvents.PLAYER_LEVELUP, 1.2f);
		else if (o == SlayerOptions.KILL_PB_SOUND) play(SoundEvents.PLAYER_LEVELUP, 1.0f);
		else if (o == SlayerOptions.BH_SOUND) play(SoundEvents.NOTE_BLOCK_PLING, 1.6f);
		else if (o == SlayerOptions.RARE_DROP_SOUND) play(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0f);
		else if (o == SlayerOptions.BANK_WARN_SOUND) play(SoundEvents.NOTE_BLOCK_BASS, 0.6f);
		else if (o == SlayerOptions.SOUND_BUFF) play(SoundEvents.NOTE_BLOCK_BELL, 0.8f);
		else if (o == SlayerOptions.SOUND_GOAL) play(SoundEvents.PLAYER_LEVELUP, 1.5f);
	}

	private static void play(Holder<SoundEvent> sound, float pitch) {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch));
	}

	private static void play(SoundEvent sound, float pitch) {
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch));
	}
}
