package io.github.virtualplaygroundv1.hypixelslayer.client.mixin;

import io.github.virtualplaygroundv1.hypixelslayer.client.bosshelp.EntityMarker;
import io.github.virtualplaygroundv1.hypixelslayer.client.bosshelp.MarkedState;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Markierte Mobs (eigener Boss, Mini-Bosse, Chiefs): Leucht-Umriss in ihrer Farbe und/oder Farbe für die Füllung merken.
 * Sven T5 "Andere Chiefs ausblenden: Durchsichtig": wie ein unsichtbarer Mitspieler halbdurchsichtig zeichnen.
 */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;F)V",
			at = @At("TAIL"))
	private void hypixelslayer$mark(Entity entity, EntityRenderState state, float partialTick, CallbackInfo ci) {
		int color = EntityMarker.color(entity);
		((MarkedState) state).hypixelslayer$setFillColor(color != 0 && EntityMarker.fill() ? color : 0);
		if (color != 0 && EntityMarker.outline()) state.outlineColor = color;
		if (EntityMarker.hideMode(entity) == 1 && state instanceof LivingEntityRenderState living) {
			living.isInvisible = true;
			living.isInvisibleToPlayer = false;
			((MarkedState) state).hypixelslayer$setFillColor(0);
		}
	}
}
