package io.github.wrrfsub.onetake.camera;

import java.util.Arrays;
import java.util.List;
import java.util.function.ToDoubleFunction;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** A smooth curve through keyframes, travelled at a steady speed. */
public final class CameraPath {
	private static final int SAMPLES_PER_SEGMENT = 64;
	private static final double STATIONARY = 1.0E-3;

	private final List<Keyframe> keyframes;
	private final Easing easing;
	private final double[] intervals;
	private final double[] distances;

	public CameraPath(List<Keyframe> keyframes, Easing easing) {
		if (keyframes.isEmpty()) {
			throw new IllegalArgumentException("A camera path needs at least one keyframe");
		}

		this.keyframes = List.copyOf(keyframes);
		this.easing = easing;
		this.intervals = intervals();
		this.distances = measure();
	}

	public double length() {
		return distances[distances.length - 1];
	}

	/** @param progress 0 at the start of the path, 1 at the end */
	public CameraPose poseAt(double progress) {
		if (keyframes.size() == 1) {
			return keyframes.getFirst().pose();
		}

		double curve = toCurve(easing.apply(Mth.clamp(progress, 0, 1)));
		int segment = Math.min((int) curve, segments() - 1);
		double t = curve - segment;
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

	private double toCurve(double progress) {
		if (length() < STATIONARY) {
			return progress * segments();
		}

		double distance = progress * length();
		int found = Arrays.binarySearch(distances, distance);

		if (found >= 0) {
			return (double) found / SAMPLES_PER_SEGMENT;
		}

		int after = -found - 1;
		double step = distances[after] - distances[after - 1];
		return (after - 1 + (distance - distances[after - 1]) / step) / SAMPLES_PER_SEGMENT;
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
