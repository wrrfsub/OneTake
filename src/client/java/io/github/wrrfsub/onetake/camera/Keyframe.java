package io.github.wrrfsub.onetake.camera;

import net.minecraft.world.phys.Vec3;

public record Keyframe(Vec3 position, Vec3 target, float fov) {
	public Keyframe {
		if (position.distanceTo(target) < 0.01) {
			throw new IllegalArgumentException("A keyframe can't look at its own position: " + position);
		}
	}

	CameraPose pose() {
		return CameraPose.lookingAt(position, target, fov);
	}
}
