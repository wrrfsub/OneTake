package io.github.wrrfsub.onetake.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.blaze3d.platform.FramerateLimitTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import io.github.wrrfsub.onetake.studio.Studio;

@Mixin(FramerateLimitTracker.class)
abstract class FramerateLimitTrackerMixin {
	@ModifyReturnValue(method = "getFramerateLimit", at = @At("RETURN"))
	private int onetake$filmAtFullSpeed(int original) {
		Studio studio = Studio.get();
		return studio.isFilming() ? studio.framerateLimit() : original;
	}
}
