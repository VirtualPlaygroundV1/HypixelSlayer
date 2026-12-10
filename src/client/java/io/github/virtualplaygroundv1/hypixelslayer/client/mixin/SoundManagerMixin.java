package io.github.virtualplaygroundv1.hypixelslayer.client.mixin;

import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.MobSoundMuter;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Unterdrückt Geräusche von stummgeschalteten Slayer-Bossen und Mini-Bossen (siehe {@link MobSoundMuter}). */
@Mixin(SoundManager.class)
public abstract class SoundManagerMixin {
	@Inject(method = "play(Lnet/minecraft/client/resources/sounds/SoundInstance;)Lnet/minecraft/client/sounds/SoundEngine$PlayResult;",
			at = @At("HEAD"), cancellable = true)
	private void hypixelslayer$muteSlayerMobs(SoundInstance sound, CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
		if (MobSoundMuter.shouldMute(sound)) cir.setReturnValue(SoundEngine.PlayResult.NOT_STARTED);
	}
}
