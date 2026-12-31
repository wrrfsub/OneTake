package io.github.wrrfsub.onetake.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import io.github.wrrfsub.onetake.studio.Studio;

@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
	@Shadow
	public abstract RenderTarget mainRenderTarget();

	@Inject(method = "render()V", at = @At("RETURN"))
	private void onetake$endFrame(CallbackInfo ci) {
		Studio.get().endFrame(mainRenderTarget());
	}
}
