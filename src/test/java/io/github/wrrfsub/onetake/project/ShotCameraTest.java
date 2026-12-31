package io.github.wrrfsub.onetake.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.IntStream;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import io.github.wrrfsub.onetake.acting.Track;
import io.github.wrrfsub.onetake.camera.CameraPose;
import io.github.wrrfsub.onetake.camera.Easing;
import io.github.wrrfsub.onetake.camera.Keyframe;

class ShotCameraTest {
	/** Goes east for ten seconds, then south. */
	private static final Track TRACK = new Track(IntStream.range(0, 400)
			.mapToObj(tick -> tick < 200 ? new Vec3(tick * 0.2, 60, 0) : new Vec3(40, 60, (tick - 200) * 0.2)).toList(), -90, 0);

	@Test
	void staysBehindWhoItFollows() {
		Shot shot = shot(new Follow("player", true), new Key(0, new Keyframe(new Vec3(-1, 62, 0), new Vec3(4, 61, 0), 60)));
		ShotCamera camera = new ShotCamera(shot, TRACK, 1, (from, to) -> 1);

		assertEquals(0, camera.poseAt(0).position().distanceTo(new Vec3(-1, 62, 0)), 0.1, "exactly where the keyframe is");
		assertEquals(0, camera.poseAt(5).position().distanceTo(new Vec3(19, 62, 0)), 0.1);
		CameraPose later = camera.poseAt(15);
		assertEquals(0, later.position().distanceTo(new Vec3(40, 62, 19)), 0.3, "went around the corner with them");
		assertEquals(0, Math.abs(later.yaw()) % 360, 3, "and looks south now");
	}

	@Test
	void canKeepItsDirection() {
		Shot shot = shot(new Follow("player", false), new Key(0, new Keyframe(new Vec3(-1, 62, 0), new Vec3(4, 61, 0), 60)));
		CameraPose later = new ShotCamera(shot, TRACK, 1, (from, to) -> 1).poseAt(15);

		assertEquals(0, later.position().distanceTo(new Vec3(35, 62, 24)), 0.3);
		assertEquals(-90, later.yaw(), 0.1);
	}

	@Test
	void comesCloserWhenSomethingIsInTheWay() {
		Shot shot = shot(new Follow("player", true), new Key(0, new Keyframe(new Vec3(-1, 62, 0), new Vec3(4, 61, 0), 60)));
		ShotCamera camera = new ShotCamera(shot, TRACK, 1, (from, to) -> from.x > 20 && from.x < 24 ? 0.4 : 1);
		double before = 0;

		for (double second = 0; second < 9; second += 0.05) {
			double distance = camera.poseAt(second).position().distanceTo(TRACK.positionAt(1 + second).add(0, 1.5, 0));
			assertTrue(before == 0 || Math.abs(distance - before) < 0.35, "jumps at " + second);
			before = distance;
			double x = TRACK.positionAt(1 + second).x;

			if (x > 20.5 && x < 23.5) {
				assertEquals(0.4 * Math.sqrt(25.25), distance, 0.6, "is close at " + second);
			}
		}
	}

	@Test
	void jumpsAlongWithTeleports() {
		Track track = new Track(IntStream.range(0, 100).mapToObj(tick -> new Vec3(tick < 50 ? tick * 0.2 : 500, 60, 0)).toList(), -90, 0);
		assertEquals(9.8, track.positionAt(49 / 20.0).x, 0.01);
		assertEquals(500, track.positionAt(50 / 20.0).x, 0.01);
	}

	private static Shot shot(Follow follow, Key... keys) {
		return new Shot("a", 20, List.of(keys), Easing.NONE, null, null, Weather.CLEAR, false, null, Effects.NONE.withFollow(follow));
	}
}
