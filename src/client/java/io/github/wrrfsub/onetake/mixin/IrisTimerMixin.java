package io.github.wrrfsub.onetake.mixin;

import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.uniforms.SystemTimeUniforms$Timer", remap = false)
abstract class IrisTimerMixin {
	@ModifyVariable(method = "beginFrame", at = @At("HEAD"), argsOnly = true, require = 0)
	private long onetake$useFilmClock(long nanos) {
		return Util.getNanos();
	}
}
