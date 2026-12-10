package io.github.virtualplaygroundv1.hypixelslayer.client.mixin;

import io.github.virtualplaygroundv1.hypixelslayer.client.bosshelp.MarkedState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Merkt sich pro Render-Zustand, ob das Modell eingefärbt werden soll (Markierung "Gefüllt"). */
@Mixin(EntityRenderState.class)
public abstract class EntityRenderStateMixin implements MarkedState {
	@Unique
	private int hypixelslayer$fill = 0;

	@Override
	public int hypixelslayer$fillColor() {
		return hypixelslayer$fill;
	}

	@Override
	public void hypixelslayer$setFillColor(int color) {
		hypixelslayer$fill = color;
	}
}
