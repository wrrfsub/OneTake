package io.github.wrrfsub.onetake.acting;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;

/**
 * How somebody stands in the world in one tick.
 *
 * @param stride how far the legs have moved, and {@code pace} how fast they move
 * @param swing how far the arm has swung, from 0 to 1
 * @param using ticks that are left of using the item in the hand, or 0
 * @param outfit index of what they wear and hold
 */
public record Moment(Vec3 position, float yaw, float bodyYaw, float pitch, float stride, float pace, float swing, boolean offhand,
		float swim, Pose pose, boolean gliding, int using, int outfit) {
	/** Further than anybody moves in a tick, so it has to be a teleport. */
	private static final double JUMP = 8;

	Moment towards(Moment next, float t) {
		if (position.distanceTo(next.position) > JUMP) {
			return t < 0.5 ? this : next;
		}

		boolean sameSwing = next.swing >= swing && next.offhand == offhand;
		return new Moment(position.lerp(next.position, t),
				Mth.rotLerp(t, yaw, next.yaw),
				Mth.rotLerp(t, bodyYaw, next.bodyYaw),
				Mth.lerp(t, pitch, next.pitch),
				Mth.lerp(t, stride, next.stride),
				Mth.lerp(t, pace, next.pace),
				sameSwing ? Mth.lerp(t, swing, next.swing) : swing,
				offhand,
				Mth.lerp(t, swim, next.swim),
				pose, gliding, using, outfit);
	}

	boolean isStill(Moment other) {
		return position.distanceToSqr(other.position) < 1.0E-6 && pose == other.pose && swing == 0 && other.swing == 0 && outfit == other.outfit;
	}
}
