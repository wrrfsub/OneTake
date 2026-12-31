package io.github.wrrfsub.onetake.mixin;

import net.minecraft.client.renderer.debug.DebugRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import io.github.wrrfsub.onetake.studio.Studio;

/** Keeps hitboxes, chunk borders and other debug shapes out of the picture. */
@Mixin(DebugRenderer.class)
abstract class DebugRendererMixin {
	@Inject(method = "emitGizmos", at = @At("HEAD"), cancellable = true)
	private void onetake$hideDebugShapes(CallbackInfo info) {
		if (Studio.get().hasCamera()) {
			info.cancel();
		}
	}
}
