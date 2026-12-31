package io.github.wrrfsub.onetake.tool;

import java.util.List;

import net.minecraft.world.phys.Vec3;

import io.github.wrrfsub.onetake.acting.Track;
import io.github.wrrfsub.onetake.camera.Keyframe;
import io.github.wrrfsub.onetake.mcp.ToolException;
import io.github.wrrfsub.onetake.project.Follow;
import io.github.wrrfsub.onetake.replay.ReplayWorld;

/**
 * Who the camera follows, as the AI describes it. Views are then told from where they stand.
 *
 * @param turns whether views are [right, up, forward] of them, or [east, up, south]
 */
record Followed(String who, Boolean turns) {
	private static final List<Double> HEAD = List.of(0.0, 1.5, 0.0);

	Follow follow() {
		return new Follow(Arguments.text("follow who", who) == null ? Follow.PLAYER : who, Arguments.flag(turns, true));
	}

	/** Somebody in the replay the player is in. */
	static Track inReplay(String who) throws Exception {
		return Game.call(() -> ReplayWorld.current().flatMap(replay -> replay.replay().track(who)).orElseThrow(() -> new ToolException(
				"Nobody called " + who + " is in the replay. Use one of the names the replay tool tells you, or " + Follow.PLAYER + " for whoever recorded it.")));
	}

	/** Puts a view that was told from where they stand into the world. */
	Keyframe place(View view, String name, Track track, double second) {
		boolean turning = follow().turns();
		Keyframe near = new View(view.at(), view.position(), view.target() == null ? HEAD : view.target(), view.fov(), view.tilt()).toKeyframe(name);
		return new Keyframe(track.toWorld(offset(near.position(), turning), second, turning), track.toWorld(offset(near.target(), turning), second, turning),
				near.fov(), near.roll());
	}

	/** Somebody who looks south has their right in the west. */
	private static Vec3 offset(Vec3 told, boolean turning) {
		return turning ? told.multiply(-1, 1, 1) : told;
	}
}
