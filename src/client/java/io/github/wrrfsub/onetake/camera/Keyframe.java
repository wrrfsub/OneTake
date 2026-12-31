package io.github.wrrfsub.onetake.camera;

import net.minecraft.world.phys.Vec3;

public record Keyframe(Vec3 position, Vec3 target, float fov) {
	public static final double MIN_DISTANCE = 0.01;
	private static final double TARGET_DISTANCE = 16;

	public Keyframe {
		if (position.distanceTo(target) < MIN_DISTANCE) {
			throw new IllegalArgumentException("A keyframe can't look at its own position: " + position);
		}
	}

	/** The keyframe that looks like the given pose. */
	public static Keyframe of(CameraPose pose) {
		return new Keyframe(pose.position(), pose.position().add(pose.direction().scale(TARGET_DISTANCE)), pose.fov());
	}

	public CameraPose pose() {
		return CameraPose.lookingAt(position, target, fov);
	}
}
