package io.github.wrrfsub.onetake.acting;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

import com.google.gson.JsonElement;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;

/** Makes the performance of somebody who walks from place to place, without anybody playing it. */
public final class Walk {
	public enum Gait {
		WALK(4.317), SPRINT(5.612), SNEAK(1.295);

		private final double speed;

		Gait(double blocksPerSecond) {
			this.speed = blocksPerSecond / Performance.TICKS_PER_SECOND;
		}
	}

	private static final double CORNER = 0.35;
	private static final double CLIMB = 0.25;
	private static final double FALL = 0.6;
	private static final float TURN = 0.35F;
	private static final float LEGS = 0.4F;
	private static final int SWING_TICKS = 6;
	private static final int PAUSE_TICKS = 14;

	private Walk() {
	}

	/**
	 * @param ground finds the place to stand on that is closest to a place
	 * @param fights whether they swing what they hold again and again
	 * @param waitSeconds how long they stand still at the end
	 */
	public static Performance along(List<Vec3> path, Gait gait, boolean fights, double waitSeconds, UnaryOperator<Vec3> ground,
			Map<EquipmentSlot, JsonElement> outfit, String skin) {
		List<Moment> moments = new ArrayList<>();
		Vec3 position = ground.apply(path.getFirst());
		float yaw = path.size() < 2 ? 0 : yawTo(position, path.get(1), 0);
		float stride = 0;
		float pace = 0;
		int next = 1;
		int waited = 0;

		while (moments.size() < Performance.MAX_TICKS && (next < path.size() || waited++ < waitSeconds * Performance.TICKS_PER_SECOND)) {
			double moved = 0;

			if (next < path.size()) {
				Vec3 goal = path.get(next);
				Vec3 offset = new Vec3(goal.x - position.x, 0, goal.z - position.z);
				moved = Math.min(gait.speed, offset.length());

				if (offset.length() <= gait.speed + (next == path.size() - 1 ? 0 : CORNER)) {
					next++;
				}

				Vec3 there = offset.lengthSqr() < 1.0E-9 ? position : position.add(offset.normalize().scale(moved));
				double floor = ground.apply(new Vec3(there.x, Math.max(position.y, Math.min(goal.y, position.y + 1)), there.z)).y;
				yaw = Mth.rotLerp(TURN, yaw, moved < 0.01 ? yaw : yawTo(position, there, yaw));
				position = new Vec3(there.x, position.y + Math.clamp(floor - position.y, -FALL, CLIMB), there.z);
			}

			pace += (float) (Math.min(1, moved * 4) - pace) * LEGS;
			stride += pace;
			int beat = moments.size() % (SWING_TICKS + PAUSE_TICKS);
			float swing = fights && beat < SWING_TICKS ? (float) beat / SWING_TICKS : 0;
			moments.add(new Moment(position, yaw, yaw, 4, stride, pace, swing, false, 0,
					gait == Gait.SNEAK ? Pose.CROUCHING : Pose.STANDING, false, 0, 0));
		}

		return new Performance(moments, List.of(outfit), skin);
	}

	private static float yawTo(Vec3 from, Vec3 to, float otherwise) {
		double x = to.x - from.x;
		double z = to.z - from.z;
		return Math.hypot(x, z) < 1.0E-6 ? otherwise : (float) Math.toDegrees(Math.atan2(-x, z));
	}
}
