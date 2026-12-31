package io.github.wrrfsub.onetake.camera;

import java.util.Arrays;
import java.util.List;
import java.util.function.ToDoubleFunction;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** A smooth curve through keyframes that reaches each of them at a set time. */
public final class CameraPath {
	private static final int SAMPLES_PER_SEGMENT = 64;
	private static final double STATIONARY = 1.0E-3;
	private static final double TURN_WEIGHT = 0.25;

	private final List<Keyframe> keyframes;
	private final double[] intervals;
	private final double[] distances;
	private final double[] travel;
	private final double[] times;
	private final double[] speeds;

	/** Travels at a steady speed, apart from the easing. */
	public CameraPath(List<Keyframe> keyframes, Easing easing) {
		this(keyframes, null, easing);
	}

	/** @param times when each keyframe is reached, from 0 to 1 and in order, or null to travel at a steady speed */
	public CameraPath(List<Keyframe> keyframes, double[] times, Easing easing) {
		if (keyframes.isEmpty()) {
			throw new IllegalArgumentException("A camera path needs at least one keyframe");
		}

		this.keyframes = List.copyOf(keyframes);
		this.intervals = intervals();
		this.distances = measure();
		this.travel = travel();
		this.times = times == null ? steadyTimes(easing) : times.clone();
		this.speeds = speeds(easing);
	}

	public double length() {
		return distances[distances.length - 1];
	}

	/** When each keyframe is reached, from 0 to 1. */
	public double[] times() {
		return times.clone();
	}

	/** @param progress 0 at the start of the path, 1 at the end */
	public CameraPose poseAt(double progress) {
		if (keyframes.size() == 1 || progress <= times[0]) {
			return keyframes.getFirst().pose();
		}

		if (progress >= times[segments()]) {
			return keyframes.getLast().pose();
		}

		int segment = 0;

		while (progress >= times[segment + 1]) {
			segment++;
		}

		double t = toCurve(segment, travelled(segment, progress));
		return new Keyframe(positionAt(segment, t), targetAt(segment, t), fovAt(segment, t)).pose();
	}

	private int segments() {
		return keyframes.size() - 1;
	}

	private double[] measure() {
		double[] measured = new double[segments() * SAMPLES_PER_SEGMENT + 1];
		Vec3 previous = keyframes.getFirst().position();

		for (int i = 1; i < measured.length; i++) {
			int segment = (i - 1) / SAMPLES_PER_SEGMENT;
			double t = (double) (i - segment * SAMPLES_PER_SEGMENT) / SAMPLES_PER_SEGMENT;
			Vec3 position = positionAt(segment, t);
			measured[i] = measured[i - 1] + position.distanceTo(previous);
			previous = position;
		}

		return measured;
	}

	private double lengthOf(int segment) {
		return distances[(segment + 1) * SAMPLES_PER_SEGMENT] - distances[segment * SAMPLES_PER_SEGMENT];
	}

	/** How far it is to each keyframe. Turning counts too, so a camera that only turns gets time for it. */
	private double[] travel() {
		double[] travel = new double[keyframes.size()];

		for (int i = 0; i < segments(); i++) {
			double turn = keyframes.get(i).target().distanceTo(keyframes.get(i + 1).target()) * TURN_WEIGHT;
			travel[i + 1] = travel[i] + Math.max(STATIONARY, Math.max(lengthOf(i), turn));
		}

		return travel;
	}

	private double[] steadyTimes(Easing easing) {
		double[] steady = new double[keyframes.size()];

		for (int i = 1; i < steady.length; i++) {
			steady[i] = i == segments() ? 1 : easing.undo(travel[i] / travel[segments()]);
		}

		return steady;
	}

	/** The speed at each keyframe. The harmonic mean keeps the camera from overshooting. */
	private double[] speeds(Easing easing) {
		double[] speeds = new double[keyframes.size()];

		if (segments() == 0) {
			return speeds;
		}

		for (int i = 1; i < segments(); i++) {
			speeds[i] = 2 / (1 / averageSpeed(i - 1) + 1 / averageSpeed(i));
		}

		speeds[0] = easing.startsSoftly() ? 0 : averageSpeed(0);
		speeds[segments()] = easing.stopsSoftly() ? 0 : averageSpeed(segments() - 1);
		return speeds;
	}

	private double averageSpeed(int segment) {
		return (travel[segment + 1] - travel[segment]) / (times[segment + 1] - times[segment]);
	}

	/** @return how much of the way to the next keyframe is done, from 0 to 1 */
	private double travelled(int segment, double progress) {
		double duration = times[segment + 1] - times[segment];
		double way = travel[segment + 1] - travel[segment];
		double t = (progress - times[segment]) / duration;
		return Mth.clamp(hermite(t, 0, 1, speeds[segment] * duration / way, speeds[segment + 1] * duration / way), 0, 1);
	}

	private double toCurve(int segment, double travelled) {
		if (lengthOf(segment) < STATIONARY) {
			return travelled;
		}

		int start = segment * SAMPLES_PER_SEGMENT;
		double distance = distances[start] + travelled * lengthOf(segment);
		int found = Arrays.binarySearch(distances, start, start + SAMPLES_PER_SEGMENT + 1, distance);

		if (found >= 0) {
			return (double) (found - start) / SAMPLES_PER_SEGMENT;
		}

		int after = Math.min(-found - 1, start + SAMPLES_PER_SEGMENT);
		double step = distances[after] - distances[after - 1];
		return (after - 1 - start + Math.min(1, (distance - distances[after - 1]) / step)) / SAMPLES_PER_SEGMENT;
	}

	private Vec3 positionAt(int segment, double t) {
		return new Vec3(
				spline(segment, t, key -> key.position().x),
				spline(segment, t, key -> key.position().y),
				spline(segment, t, key -> key.position().z));
	}

	private Vec3 targetAt(int segment, double t) {
		return new Vec3(
				spline(segment, t, key -> key.target().x),
				spline(segment, t, key -> key.target().y),
				spline(segment, t, key -> key.target().z));
	}

	private float fovAt(int segment, double t) {
		return (float) spline(segment, t, Keyframe::fov);
	}

	/** Centripetal Catmull-Rom, which never loops or flies backwards when keyframes are spaced unevenly. */
	private double spline(int segment, double t, ToDoubleFunction<Keyframe> value) {
		double from = value.applyAsDouble(keyframes.get(segment));
		double to = value.applyAsDouble(keyframes.get(segment + 1));
		double slope = (to - from) / intervals[segment];
		double startSlope = segment == 0 ? slope : slopeAt(segment, value);
		double endSlope = segment == segments() - 1 ? slope : slopeAt(segment + 1, value);
		return hermite(t, from, to, startSlope * intervals[segment], endSlope * intervals[segment]);
	}

	private double slopeAt(int keyframe, ToDoubleFunction<Keyframe> value) {
		double before = value.applyAsDouble(keyframes.get(keyframe - 1));
		double here = value.applyAsDouble(keyframes.get(keyframe));
		double after = value.applyAsDouble(keyframes.get(keyframe + 1));
		double left = intervals[keyframe - 1];
		double right = intervals[keyframe];
		return (here - before) / left - (after - before) / (left + right) + (after - here) / right;
	}

	private double[] intervals() {
		double[] intervals = new double[segments()];

		for (int i = 0; i < intervals.length; i++) {
			Keyframe from = keyframes.get(i);
			Keyframe to = keyframes.get(i + 1);
			double distance = from.position().distanceTo(to.position()) + from.target().distanceTo(to.target());
			intervals[i] = Math.sqrt(Math.max(distance, STATIONARY));
		}

		return intervals;
	}

	private static double hermite(double t, double from, double to, double startSlope, double endSlope) {
		double t2 = t * t;
		double t3 = t2 * t;
		return from
				+ startSlope * (t3 - 2 * t2 + t)
				+ (to - from) * (3 * t2 - 2 * t3)
				+ endSlope * (t3 - t2);
	}
}
