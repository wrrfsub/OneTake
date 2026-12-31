package io.github.wrrfsub.onetake.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import io.github.wrrfsub.onetake.studio.Studio;

/** The game leaves the sky transparent, and transparent parts of a picture are missing when a screen draws it. */
@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
	@ModifyExpressionValue(method = "lambda$render$0", at = @At(value = "CONSTANT", args = "floatValue=0"))
	private float onetake$fillSky(float alpha) {
		return Studio.get().hasMonitor() ? 1 : alpha;
	}
}
