package io.github.wrrfsub.onetake.tool;

import java.util.List;

import net.minecraft.world.phys.Vec3;

import io.github.wrrfsub.onetake.camera.Keyframe;
import io.github.wrrfsub.onetake.mcp.ToolException;

/**
 * A camera view as the AI describes it.
 *
 * @param at when the camera gets there, for views on a path
 */
record View(Double at, List<Double> position, List<Double> target, Double fov, Double tilt) {
	private static final double DEFAULT_FOV = 60;

	Keyframe toKeyframe(String name) {
		Vec3 from = Arguments.position(name + " position", position);
		Vec3 to = Arguments.position(name + " target", target);
		float angle = (float) Arguments.number(name + " fov", fov, 10, 110, DEFAULT_FOV);

		if (from.distanceTo(to) < Keyframe.MIN_DISTANCE) {
			throw new ToolException(name + " looks at its own position. Move the target away from the camera.");
		}

		return new Keyframe(from, to, angle, (float) Arguments.number(name + " tilt", tilt, -180, 180, 0));
	}
}
