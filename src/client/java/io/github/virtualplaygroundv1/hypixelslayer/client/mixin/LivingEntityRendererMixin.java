package io.github.virtualplaygroundv1.hypixelslayer.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.virtualplaygroundv1.hypixelslayer.client.bosshelp.MarkedState;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Markierung "Gefüllt": direkt nach dem Modell wird es ein zweites Mal als halbdurchsichtige, einfarbige Schicht gezeichnet.
 * (Einfärben über den Modell-Farbton geht nicht: Wölfe ignorieren ihn, Rüstung verdeckt ihn.)
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
	@Unique
	private static final RenderType hypixelslayer$FILL = RenderTypes.entityTranslucentEmissive(
			Identifier.fromNamespaceAndPath("hypixelslayer", "textures/misc/white.png"));

	@Shadow
	protected EntityModel<?> model;

	@SuppressWarnings({"unchecked", "rawtypes"})
	@Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
			at = @At(value = "INVOKE", shift = At.Shift.AFTER, ordinal = 0,
					target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/texture/TextureAtlasSprite;ILnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;)V"))
	private void hypixelslayer$fill(LivingEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector,
									CameraRenderState camera, CallbackInfo ci) {
		int color = ((MarkedState) state).hypixelslayer$fillColor();
		if (color == 0) return;
		int tint = (0x90 << 24) | (color & 0xFFFFFF);
		collector.submitModel((Model) model, state, poseStack, hypixelslayer$FILL, 0xF000F0, OverlayTexture.NO_OVERLAY, tint, null, 0, null);
	}
}
