package io.github.wrrfsub.onetake.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import io.github.wrrfsub.onetake.camera.CameraPose;
import io.github.wrrfsub.onetake.studio.Studio;

@Mixin(Camera.class)
abstract class CameraMixin {
	@Unique
	private static final double HEAD_SIZE = 1;

	@Shadow
	private boolean detached;

	@Shadow
	private Entity entity;

	@Shadow
	@Final
	private Quaternionf rotation;

	@Shadow
	@Final
	private Vector3f up;

	@Shadow
	@Final
	private Vector3f left;

	@Shadow
	protected abstract void setRotation(float yRot, float xRot);

	@Shadow
	protected abstract void setPosition(Vec3 position);

	@Inject(method = "alignWithEntity", at = @At("RETURN"))
	private void onetake$placeCamera(float partialTicks, CallbackInfo ci) {
		Studio studio = Studio.get();
		studio.pose().ifPresent(pose -> {
			setRotation(pose.yaw(), pose.pitch());
			onetake$lean(pose.roll());
			setPosition(pose.position());
			boolean insideHead = pose.position().distanceTo(entity.getEyePosition(partialTicks)) < HEAD_SIZE;
			detached = studio.showsPlayer() && !insideHead;
		});
	}

	@Unique
	private void onetake$lean(float roll) {
		if (roll != 0) {
			rotation.rotateZ((float) Math.toRadians(-roll));
			rotation.transform(up.set(0, 1, 0));
			rotation.transform(left.set(-1, 0, 0));
		}
	}

	@ModifyReturnValue(method = "calculateFov", at = @At("RETURN"))
	private float onetake$setFov(float original) {
		return Studio.get().pose().map(CameraPose::fov).orElse(original);
	}
}
