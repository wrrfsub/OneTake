package io.github.wrrfsub.onetake.camera;

import net.minecraft.world.phys.Vec3;

/** @param roll how far the camera leans to the right, in degrees */
public record Keyframe(Vec3 position, Vec3 target, float fov, float roll) {
	public static final double MIN_DISTANCE = 0.01;
	private static final double TARGET_DISTANCE = 16;

	public Keyframe {
		if (position.distanceTo(target) < MIN_DISTANCE) {
			throw new IllegalArgumentException("A keyframe can't look at its own position: " + position);
		}
	}

	public Keyframe(Vec3 position, Vec3 target, float fov) {
		this(position, target, fov, 0);
	}

	/** The keyframe that looks like the given pose. */
	public static Keyframe of(CameraPose pose) {
		return new Keyframe(pose.position(), pose.position().add(pose.direction().scale(TARGET_DISTANCE)), pose.fov(), pose.roll());
	}

	public Keyframe withFov(float fov) {
		return new Keyframe(position, target, fov, roll);
	}

	public Keyframe withRoll(float roll) {
		return new Keyframe(position, target, fov, roll);
	}

	/** From another place, but looking at the same one. Stays where it is if that would be the same place. */
	public Keyframe movedBy(Vec3 way) {
		Vec3 moved = position.add(way);
		return moved.distanceTo(target) < MIN_DISTANCE ? this : new Keyframe(moved, target, fov, roll);
	}

	public CameraPose pose() {
		return CameraPose.lookingAt(position, target, fov, roll);
	}
}
