package io.github.virtualplaygroundv1.hypixelslayer.client.mixin;

import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.BuffTracker;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fußtext der Tab-Liste mitlesen (Hypixel zeigt dort "Active Effects" und "Cookie Buff" mit Restzeit). */
@Mixin(PlayerTabOverlay.class)
public abstract class PlayerTabOverlayMixin {
	@Inject(method = "setFooter(Lnet/minecraft/network/chat/Component;)V", at = @At("HEAD"))
	private void hypixelslayer$footer(Component footer, CallbackInfo ci) {
		BuffTracker.onFooter(footer);
	}
}
