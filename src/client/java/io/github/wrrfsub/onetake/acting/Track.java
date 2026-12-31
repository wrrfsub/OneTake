package io.github.wrrfsub.onetake.acting;

import java.util.List;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** The way somebody goes, without the small movements that would make a camera shake that follows them. */
public final class Track {
	private static final int SMOOTH_TICKS = 8;
	private static final int TURN_TICKS = 14;
	private static final double STANDING = 0.04;

	private final Vec3[] positions;
	private final float[] headings;

	private final int firstTick;

	public Track(Performance performance) {
		this(performance.moments().stream().map(Moment::position).toList(), performance.moments().getFirst().bodyYaw(), 0);
	}

	/**
	 * @param steps where they are in each tick
	 * @param yaw where they look before they move
	 * @param firstTick the tick of the first step
	 */
	public Track(List<Vec3> steps, float yaw, int firstTick) {
		this.firstTick = firstTick;
		positions = smooth(smooth(steps.toArray(Vec3[]::new), SMOOTH_TICKS), SMOOTH_TICKS);
		headings = new float[positions.length];
		Vec3[] directions = new Vec3[positions.length];
		Vec3 direction = looking(yaw);

		for (int i = 0; i < positions.length; i++) {
			Vec3 step = positions[Math.min(i + 1, positions.length - 1)].subtract(positions[Math.max(0, i - 1)]).multiply(1, 0, 1);
			direction = step.length() > STANDING ? step.normalize() : direction;
			directions[i] = direction;
		}

		directions = smooth(smooth(directions, TURN_TICKS), TURN_TICKS);

		for (int i = 0; i < directions.length; i++) {
			headings[i] = (float) Math.toDegrees(Mth.atan2(-directions[i].x, directions[i].z));
		}
	}

	public Vec3 positionAt(double second) {
		double tick = tickAt(second);
		int before = (int) tick;
		Vec3 next = positions[Math.min(before + 1, positions.length - 1)];
		return positions[before].distanceTo(next) < Moment.JUMP ? positions[before].lerp(next, tick - before) : positions[(int) Math.round(tick)];
	}

	/** @return where they go, as a yaw */
	public float headingAt(double second) {
		double tick = tickAt(second);
		int before = (int) tick;
		return Mth.rotLerp((float) (tick - before), headings[before], headings[Math.min(before + 1, headings.length - 1)]);
	}

	/** @param turns whether the offset is told as if they were looking south, whatever way they go */
	public Vec3 toWorld(Vec3 offset, double second, boolean turns) {
		return turned(offset, turns ? headingAt(second) : 0).add(positionAt(second));
	}

	/** The opposite of {@link #toWorld}. */
	public Vec3 toOffset(Vec3 position, double second, boolean turns) {
		return turned(position.subtract(positionAt(second)), turns ? -headingAt(second) : 0);
	}

	/** Turns around the y axis like a yaw does. */
	private static Vec3 turned(Vec3 offset, float yaw) {
		return offset.yRot((float) Math.toRadians(-yaw));
	}

	private double tickAt(double second) {
		return Math.clamp(second * Performance.TICKS_PER_SECOND - firstTick, 0, positions.length - 1);
	}

	private static Vec3 looking(float yaw) {
		return new Vec3(-Math.sin(Math.toRadians(yaw)), 0, Math.cos(Math.toRadians(yaw)));
	}

	/** Each value becomes the average of the ones around it. At the ends and around teleports, there are fewer on both sides. */
	private static Vec3[] smooth(Vec3[] values, int reach) {
		Vec3[] smooth = new Vec3[values.length];

		for (int start = 0, end; start < values.length; start = end) {
			end = start + 1;

			while (end < values.length && values[end].distanceTo(values[end - 1]) < Moment.JUMP) {
				end++;
			}

			smooth(values, smooth, start, end, reach);
		}

		return smooth;
	}

	private static void smooth(Vec3[] values, Vec3[] smooth, int start, int end, int reach) {
		Vec3[] sums = new Vec3[end - start + 1];
		sums[0] = Vec3.ZERO;

		for (int i = 0; i < end - start; i++) {
			sums[i + 1] = sums[i].add(values[start + i].subtract(values[start]));
		}

		for (int i = 0; i < end - start; i++) {
			int side = Math.min(reach, Math.min(i, end - start - 1 - i));
			smooth[start + i] = sums[i + side + 1].subtract(sums[i - side]).scale(1.0 / (2 * side + 1)).add(values[start]);
		}
	}
}
