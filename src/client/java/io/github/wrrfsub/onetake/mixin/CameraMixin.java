package io.github.wrrfsub.onetake.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.world.phys.Vec3;

import io.github.wrrfsub.onetake.camera.CameraPose;
import io.github.wrrfsub.onetake.studio.Studio;

@Mixin(Camera.class)
abstract class CameraMixin {
	@Shadow
	private boolean detached;

	@Shadow
	protected abstract void setRotation(float yRot, float xRot);

	@Shadow
	protected abstract void setPosition(Vec3 position);

	@Inject(method = "alignWithEntity", at = @At("RETURN"))
	private void onetake$placeCamera(float partialTicks, CallbackInfo ci) {
		Studio studio = Studio.get();
		studio.pose().ifPresent(pose -> {
			setRotation(pose.yaw(), pose.pitch());
			setPosition(pose.position());
			detached = studio.showsPlayer();
		});
	}

	@ModifyReturnValue(method = "calculateFov", at = @At("RETURN"))
	private float onetake$setFov(float original) {
		return Studio.get().pose().map(CameraPose::fov).orElse(original);
	}
}
