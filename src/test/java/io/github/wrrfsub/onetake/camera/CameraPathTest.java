package io.github.wrrfsub.onetake.camera;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.Stream;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class CameraPathTest {
	private static final Vec3 TARGET = new Vec3(0, 60, 0);

	@Test
	void passesThroughFirstAndLastKeyframe() {
		CameraPath path = path(new Vec3(10, 70, 0), new Vec3(0, 72, 10), new Vec3(-30, 80, 0));

		assertClose(new Vec3(10, 70, 0), path.poseAt(0).position());
		assertClose(new Vec3(-30, 80, 0), path.poseAt(1).position());
	}

	@Test
	void movesAtSteadySpeedThroughUnevenKeyframes() {
		CameraPath path = path(new Vec3(1, 70, 0), new Vec3(3, 70, 0), new Vec3(60, 70, 5), new Vec3(70, 75, 40));
		int steps = 200;
		double expected = path.length() / steps;

		for (int i = 0; i < steps; i++) {
			Vec3 from = path.poseAt((double) i / steps).position();
			Vec3 to = path.poseAt((double) (i + 1) / steps).position();
			assertEquals(expected, from.distanceTo(to), expected * 0.05, "step " + i);
		}
	}

	@Test
	void neverFliesBackwardsBetweenUnevenKeyframes() {
		CameraPath path = path(new Vec3(1, 70, 0), new Vec3(3, 70, 0), new Vec3(60, 70, 0), new Vec3(62, 70, 0));

		for (int i = 0; i < 500; i++) {
			assertTrue(path.poseAt(i / 500.0).position().x <= path.poseAt((i + 1) / 500.0).position().x, "step " + i);
		}
	}

	@Test
	void staysPreciseFarFromTheOrigin() {
		Vec3 far = new Vec3(29_000_000, 0, 29_000_000);
		CameraPath near = path(new Vec3(10, 70, 0), new Vec3(0, 72, 10));
		CameraPath remote = new CameraPath(List.of(
				new Keyframe(new Vec3(10, 70, 0).add(far), TARGET.add(far), 60),
				new Keyframe(new Vec3(0, 72, 10).add(far), TARGET.add(far), 60)), Easing.NONE);

		for (double t = 0; t <= 1; t += 0.01) {
			assertTrue(near.poseAt(t).position().add(far).distanceTo(remote.poseAt(t).position()) < 1.0E-3);
		}
	}

	@Test
	void turnsWithoutMoving() {
		Vec3 position = new Vec3(0, 64, 0);
		CameraPath path = new CameraPath(List.of(
				new Keyframe(position, new Vec3(0, 64, 10), 60),
				new Keyframe(position, new Vec3(-10, 64, 0), 60)), Easing.NONE);

		assertEquals(0, path.poseAt(0).yaw(), 1.0E-3);
		assertEquals(45, path.poseAt(0.5).yaw(), 1.0E-3);
		assertEquals(90, path.poseAt(1).yaw(), 1.0E-3);
	}

	@Test
	void reachesKeyframesAtTheirTimes() {
		List<Keyframe> keyframes = Stream.of(new Vec3(0, 70, 5), new Vec3(3, 70, 5), new Vec3(40, 72, 5), new Vec3(41, 72, 5))
				.map(position -> new Keyframe(position, TARGET, 60)).toList();
		double[] times = {0.1, 0.5, 0.6, 0.9};

		for (Easing easing : Easing.values()) {
			CameraPath path = new CameraPath(keyframes, times, easing);

			for (int i = 0; i < times.length; i++) {
				assertClose(keyframes.get(i).position(), path.poseAt(times[i]).position());
			}

			assertClose(keyframes.getFirst().position(), path.poseAt(0).position());
			assertClose(keyframes.getLast().position(), path.poseAt(1).position());
		}
	}

	@Test
	void neverJumpsBetweenKeyframesWithSetTimes() {
		CameraPath path = new CameraPath(Stream.of(new Vec3(0, 70, 5), new Vec3(3, 70, 5), new Vec3(40, 72, 5), new Vec3(41, 72, 5))
				.map(position -> new Keyframe(position, TARGET, 60)).toList(), new double[] {0, 0.45, 0.7, 1}, Easing.BOTH);
		double before = 0;

		for (int i = 0; i < 1000; i++) {
			double step = path.poseAt(i / 1000.0).position().distanceTo(path.poseAt((i + 1) / 1000.0).position());
			assertTrue(Math.abs(step - before) < 0.02, "the speed jumps at step " + i);
			before = step;
		}
	}

	@Test
	void easingStartsAndStopsSoftly() {
		CameraPath path = new CameraPath(Stream.of(new Vec3(0, 70, 5), new Vec3(20, 70, 5), new Vec3(40, 70, 5))
				.map(position -> new Keyframe(position, TARGET, 60)).toList(), Easing.BOTH);
		double start = path.poseAt(0).position().distanceTo(path.poseAt(0.01).position());
		double middle = path.poseAt(0.5).position().distanceTo(path.poseAt(0.51).position());
		double end = path.poseAt(0.99).position().distanceTo(path.poseAt(1).position());

		assertTrue(start < middle / 5 && end < middle / 5, start + ", " + middle + ", " + end);
		assertEquals(20, path.poseAt(0.5).position().x, 1.0E-3);
	}

	@ParameterizedTest
	@EnumSource(Easing.class)
	void easingKeepsStartAndEndAndNeverGoesBack(Easing easing) {
		assertEquals(0, easing.apply(0), 1.0E-9);
		assertEquals(1, easing.apply(1), 1.0E-9);

		for (int i = 0; i < 100; i++) {
			assertTrue(easing.apply(i / 100.0) <= easing.apply((i + 1) / 100.0));
		}
	}

	@Test
	void rejectsImpossibleInput() {
		assertThrows(IllegalArgumentException.class, () -> new CameraPath(List.of(), Easing.NONE));
		assertThrows(IllegalArgumentException.class, () -> new Keyframe(TARGET, TARGET, 60));
	}

	private static CameraPath path(Vec3... positions) {
		return new CameraPath(List.of(positions).stream().map(position -> new Keyframe(position, TARGET, 60)).toList(), Easing.NONE);
	}

	private static void assertClose(Vec3 expected, Vec3 actual) {
		assertEquals(0, expected.distanceTo(actual), 1.0E-6, () -> expected + " but was " + actual);
	}
}
