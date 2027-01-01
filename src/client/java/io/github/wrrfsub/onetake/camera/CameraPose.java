package io.github.wrrfsub.onetake.camera;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** @param roll how far the camera leans to the right, in degrees */
public record CameraPose(Vec3 position, float yaw, float pitch, float fov, float roll) {
	public CameraPose(Vec3 position, float yaw, float pitch, float fov) {
		this(position, yaw, pitch, fov, 0);
	}

	public static CameraPose lookingAt(Vec3 position, Vec3 target, float fov, float roll) {
		Vec3 offset = target.subtract(position);
		double horizontal = Math.hypot(offset.x, offset.z);
		float yaw = horizontal < 1.0E-6 ? 0 : (float) Math.toDegrees(Math.atan2(-offset.x, offset.z));
		float pitch = (float) -Math.toDegrees(Math.atan2(offset.y, horizontal));
		return new CameraPose(position, yaw, pitch, fov, roll);
	}

	public Vec3 direction() {
		double yawRadians = Math.toRadians(yaw);
		double pitchRadians = Math.toRadians(pitch);
		double horizontal = Math.cos(pitchRadians);
		return new Vec3(-Math.sin(yawRadians) * horizontal, -Math.sin(pitchRadians), Math.cos(yawRadians) * horizontal);
	}

	/** To the right of the picture. */
	public Vec3 right() {
		double angle = Math.toRadians(roll);
		return level().scale(Math.cos(angle)).subtract(level().cross(direction()).scale(Math.sin(angle)));
	}

	/** To the top of the picture. */
	public Vec3 up() {
		double angle = Math.toRadians(roll);
		return level().cross(direction()).scale(Math.cos(angle)).add(level().scale(Math.sin(angle)));
	}

	private Vec3 level() {
		double angle = Math.toRadians(yaw);
		return new Vec3(-Math.cos(angle), 0, -Math.sin(angle));
	}

	public double degreesTo(CameraPose other) {
		return Math.toDegrees(Math.acos(Mth.clamp(direction().dot(other.direction()), -1, 1)));
	}
}
