package io.github.wrrfsub.onetake.camera;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public record CameraPose(Vec3 position, float yaw, float pitch, float fov) {
	public static CameraPose lookingAt(Vec3 position, Vec3 target, float fov) {
		Vec3 offset = target.subtract(position);
		double horizontal = Math.hypot(offset.x, offset.z);
		float yaw = horizontal < 1.0E-6 ? 0 : (float) Math.toDegrees(Math.atan2(-offset.x, offset.z));
		float pitch = (float) -Math.toDegrees(Math.atan2(offset.y, horizontal));
		return new CameraPose(position, yaw, pitch, fov);
	}

	public Vec3 direction() {
		double yawRadians = Math.toRadians(yaw);
		double pitchRadians = Math.toRadians(pitch);
		double horizontal = Math.cos(pitchRadians);
		return new Vec3(-Math.sin(yawRadians) * horizontal, -Math.sin(pitchRadians), Math.cos(yawRadians) * horizontal);
	}

	public double degreesTo(CameraPose other) {
		return Math.toDegrees(Math.acos(Mth.clamp(direction().dot(other.direction()), -1, 1)));
	}
}
