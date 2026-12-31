package io.github.wrrfsub.onetake.project;

import java.util.List;
import java.util.function.ToDoubleBiFunction;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import io.github.wrrfsub.onetake.acting.Track;
import io.github.wrrfsub.onetake.camera.CameraPath;
import io.github.wrrfsub.onetake.camera.CameraPose;
import io.github.wrrfsub.onetake.camera.Keyframe;
import io.github.wrrfsub.onetake.camera.Shake;

/** Where the camera is in every moment of a shot. */
public final class ShotCamera {
	private static final double SAMPLES_PER_SECOND = 10;
	private static final int SOFTNESS = 4;
	private static final Vec3 HEAD = new Vec3(0, 1.5, 0);

	private final Shot shot;
	private final CameraPath path;
	private final Track track;
	private final double start;
	/** How far the camera is from who it follows, in parts of what the keyframes say, or null. */
	private final double[] closeness;

	/** A camera that follows nobody. */
	public ShotCamera(Shot shot) {
		this(shot, null, 0, (from, to) -> 1);
	}

	/**
	 * @param track the way of whoever the camera follows, or null
	 * @param start where on the track the shot starts, in seconds
	 * @param free which part of the way between two points has no blocks. The camera comes closer when something is in the way
	 */
	public ShotCamera(Shot shot, Track track, double start, ToDoubleBiFunction<Vec3, Vec3> free) {
		this.shot = shot;
		this.track = track;
		this.start = start;
		List<Keyframe> views = shot.keys().stream().map(key -> toTrack(key.view(), key.at())).toList();
		this.path = new CameraPath(views, shot.keys().stream().mapToDouble(key -> key.at() / shot.seconds()).toArray(), shot.easing());
		this.closeness = track == null ? null : closeness(free);
	}

	public CameraPose poseAt(double second) {
		return Shake.apply(steadyPoseAt(second), shot.effects().shake(), second);
	}

	/** Without the shaking. */
	public CameraPose steadyPoseAt(double second) {
		CameraPose pose = fromTrack(path.poseAt(second / shot.seconds()), second);

		if (closeness == null) {
			return pose;
		}

		double sample = Math.clamp(second * SAMPLES_PER_SECOND, 0, closeness.length - 1);
		int before = (int) sample;
		double part = Mth.lerp(sample - before, closeness[before], closeness[Math.min(before + 1, closeness.length - 1)]);
		return new CameraPose(headAt(second).lerp(pose.position(), part), pose.yaw(), pose.pitch(), pose.fov(), pose.roll());
	}

	/** @return how close the camera would come to the middle of who it follows, if nothing was in the way */
	public double closest() {
		double closest = Double.MAX_VALUE;

		for (int i = 0; track != null && i < closeness.length; i++) {
			double second = i / SAMPLES_PER_SECOND;
			Vec3 offset = fromTrack(path.poseAt(second / shot.seconds()), second).position().subtract(headAt(second));
			closest = Math.min(closest, offset.y > HEAD.y ? offset.length() : offset.horizontalDistance());
		}

		return closest;
	}

	/** Comes closer shortly before something is in the way, and goes back slowly. */
	private double[] closeness(ToDoubleBiFunction<Vec3, Vec3> free) {
		double[] parts = new double[(int) Math.ceil(shot.seconds() * SAMPLES_PER_SECOND) + 1];

		for (int i = 0; i < parts.length; i++) {
			double second = i / SAMPLES_PER_SECOND;
			parts[i] = free.applyAsDouble(headAt(second), fromTrack(path.poseAt(second / shot.seconds()), second).position());
		}

		return average(lowest(parts));
	}

	private static double[] lowest(double[] values) {
		double[] lowest = new double[values.length];

		for (int i = 0; i < values.length; i++) {
			lowest[i] = 1;

			for (int j = Math.max(0, i - SOFTNESS); j <= Math.min(values.length - 1, i + SOFTNESS); j++) {
				lowest[i] = Math.min(lowest[i], values[j]);
			}
		}

		return lowest;
	}

	private static double[] average(double[] values) {
		double[] average = new double[values.length];

		for (int i = 0; i < values.length; i++) {
			for (int j = i - SOFTNESS; j <= i + SOFTNESS; j++) {
				average[i] += values[Math.clamp(j, 0, values.length - 1)] / (2 * SOFTNESS + 1);
			}
		}

		return average;
	}

	private Vec3 headAt(double second) {
		return track.positionAt(onTrack(second)).add(HEAD);
	}

	private CameraPose fromTrack(CameraPose pose, double second) {
		if (track == null) {
			return pose;
		}

		boolean turns = shot.effects().follow().turns();
		float turn = turns ? track.headingAt(onTrack(second)) : 0;
		return new CameraPose(track.toWorld(pose.position(), onTrack(second), turns), pose.yaw() + turn, pose.pitch(), pose.fov(), pose.roll());
	}

	private Keyframe toTrack(Keyframe view, double second) {
		if (track == null) {
			return view;
		}

		boolean turns = shot.effects().follow().turns();
		return new Keyframe(track.toOffset(view.position(), onTrack(second), turns), track.toOffset(view.target(), onTrack(second), turns),
				view.fov(), view.roll());
	}

	private double onTrack(double second) {
		return start + shot.effects().pace().worldSecond(second, shot.seconds());
	}
}
