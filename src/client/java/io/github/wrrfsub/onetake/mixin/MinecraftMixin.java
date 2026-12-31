package io.github.wrrfsub.onetake.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import io.github.wrrfsub.onetake.studio.Studio;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
	@Inject(method = "runTick", at = @At("HEAD"))
	private void onetake$beginFrame(boolean advanceGameTime, CallbackInfo ci) {
		Studio.get().beginFrame();
	}
}
