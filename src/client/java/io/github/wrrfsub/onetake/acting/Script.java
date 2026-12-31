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

/**
 * What somebody does whom nobody plays.
 *
 * @param path places they go to, one after the other. They start at the first
 * @param lookAt what they look at, or null to look where they go
 * @param delay how long they stand still before they start, in seconds
 * @param stay how long they stay at the end, in seconds
 * @param jumps whether they jump all the time while they go
 * @param variant people with other numbers do the same thing in another way
 */
public record Script(List<Vec3> path, Gait gait, Deed deed, Vec3 lookAt, double delay, double stay, boolean jumps, int variant) {
	public enum Gait {
		WALK(4.3), SPRINT(5.6), SNEAK(1.3), SWIM(3.4), GLIDE(20);

		private final double speed;

		Gait(double blocksPerSecond) {
			this.speed = blocksPerSecond / Performance.TICKS_PER_SECOND;
		}

		private boolean usesGround() {
			return this != SWIM && this != GLIDE;
		}
	}

	/** Fighting is also possible on the way, everything else is done where they stay. */
	public enum Deed {
		NONE, FIGHT, MINE, DANCE, CHEER, WAVE
	}

	public Script {
		path = List.copyOf(path);
	}

	/** The same thing a bit further away and later, by somebody else. */
	public Script by(int variant, Vec3 offset, double later) {
		return new Script(path.stream().map(place -> place.add(offset)).toList(), gait, deed, lookAt, delay + later, stay, jumps, variant);
	}

	/**
	 * @param ground finds the place to stand on that is closest to a place
	 * @param skin or null for the skin of the player
	 * @param vanishes whether they are gone afterwards
	 */
	public Performance perform(UnaryOperator<Vec3> ground, Map<EquipmentSlot, JsonElement> outfit, Skin skin, boolean vanishes) {
		return new Performance(new Walker(this, ground).walk(), List.of(outfit), skin, vanishes);
	}

	private static final class Walker {
		private static final double CORNER = 0.35;
		private static final double AIR_CORNER = 2.5;
		private static final double AIR_TURN = 0.12;
		private static final double CLIMB = 0.25;
		private static final double FALL = 0.6;
		private static final float TURN = 0.35F;
		private static final float LEGS = 0.4F;
		private static final int SWING_TICKS = 6;
		private static final int PAUSE_TICKS = 8;
		private static final int JUMP_TICKS = 12;
		private static final double JUMP_HEIGHT = 1.25;
		private static final float MOST_HEAD_TURN = 60;

		private final Script script;
		private final UnaryOperator<Vec3> ground;
		private final List<Moment> moments = new ArrayList<>();
		private Vec3 position;
		private Vec3 direction;
		private float yaw;
		private float stride;
		private float pace;
		private int next = 1;
		private boolean inAir;

		private Walker(Script script, UnaryOperator<Vec3> ground) {
			this.script = script;
			this.ground = ground;
			this.position = grounded(script.path().getFirst());
			Vec3 goal = script.path().size() > 1 ? script.path().get(1) : script.lookAt() == null ? position.add(0, 0, 1) : script.lookAt();
			this.yaw = yawTo(position, goal, 0);
			this.direction = goal.subtract(position).normalize();
		}

		private Vec3 grounded(Vec3 place) {
			return script.gait().usesGround() ? ground.apply(place) : place;
		}

		private List<Moment> walk() {
			int waiting = (int) (script.delay() * Performance.TICKS_PER_SECOND);
			int staying = (int) (script.stay() * Performance.TICKS_PER_SECOND);

			for (int tick = 0; tick < waiting && !isFull(); tick++) {
				add(position, 0, Deed.NONE, tick);
			}

			while (next < script.path().size() && !isFull()) {
				Vec3 before = position;
				go(script.path().get(next));
				add(position, position.subtract(before).horizontalDistance(), script.deed() == Deed.FIGHT ? Deed.FIGHT : Deed.NONE, moments.size());
			}

			for (int tick = 0; (tick <= staying || inAir) && !isFull(); tick++) {
				stay(tick + script.variant() * 5);
			}

			return moments;
		}

		private boolean isFull() {
			return moments.size() >= Performance.MAX_TICKS;
		}

		private void go(Vec3 goal) {
			boolean last = next == script.path().size() - 1;

			if (script.gait().usesGround()) {
				Vec3 offset = goal.subtract(position).multiply(1, 0, 1);
				double moved = Math.min(script.gait().speed * (script.jumps() ? 1.25 : 1), offset.length());
				next += offset.length() <= moved + (last ? 0 : CORNER) ? 1 : 0;
				Vec3 there = offset.lengthSqr() < 1.0E-9 ? position : position.add(offset.normalize().scale(moved));
				double floor = ground.apply(new Vec3(there.x, Math.max(position.y, Math.min(goal.y, position.y + 1)), there.z)).y;
				yaw = Mth.rotLerp(TURN, yaw, yawTo(position, there, yaw));
				position = new Vec3(there.x, position.y + Math.clamp(floor - position.y, -FALL, CLIMB), there.z);
				return;
			}

			Vec3 offset = goal.subtract(position);
			direction = direction.lerp(offset.normalize(), last && offset.length() < AIR_CORNER ? 1 : AIR_TURN).normalize();
			boolean passed = offset.length() < AIR_CORNER && offset.dot(direction) <= script.gait().speed;
			next += offset.length() <= script.gait().speed || passed ? 1 : 0;
			position = position.add(direction.scale(Math.min(script.gait().speed, Math.max(offset.length(), 0.01))));
			yaw = yawTo(Vec3.ZERO, direction, yaw);
		}

		/** @param beat ticks, not the same for everybody, so that they don't all move at once */
		private void stay(int beat) {
			Vec3 place = position;
			double moved = 0;

			if (script.deed() == Deed.FIGHT && script.gait().usesGround()) {
				Vec3 side = Vec3.directionFromRotation(0, yaw + 90).scale(Math.sin(beat * 0.17) * 0.8);
				Vec3 forward = Vec3.directionFromRotation(0, yaw).scale(Math.sin(beat * 0.31) * 0.35);
				place = grounded(position.add(side).add(forward));
				moved = 0.13;
			}

			if (script.lookAt() != null) {
				yaw = Mth.rotLerp(TURN, yaw, yawTo(place, script.lookAt(), yaw));
			}

			add(place, moved, script.deed(), beat);
		}

		private void add(Vec3 place, double moved, Deed deed, int beat) {
			boolean moving = moved > 0.01;
			pace += (float) (Math.min(1, moved * 4) - pace) * LEGS;
			stride += pace;
			boolean dancing = deed == Deed.DANCE;
			boolean spinning = dancing && script.variant() % 3 == 1;
			boolean hopping = script.jumps() && moving || deed == Deed.CHEER || spinning || deed == Deed.FIGHT && beat % 40 < JUMP_TICKS;
			double hop = hopping ? jump(beat) : 0;
			inAir = hop > 0;
			float body = yaw + (spinning ? beat * 24 : dancing ? (float) Math.sin(beat * 0.4) * 35 : 0);
			float head = body;
			float pitch = deed == Deed.MINE ? 42 : 4;

			if (script.lookAt() != null && !dancing) {
				head = body + Math.clamp(Mth.wrapDegrees(yawTo(place, script.lookAt(), body) - body), -MOST_HEAD_TURN, MOST_HEAD_TURN);
				pitch = pitchTo(place.add(0, 1.6, 0), script.lookAt());
			}

			boolean gliding = script.gait() == Gait.GLIDE;
			boolean swimming = script.gait() == Gait.SWIM;

			if (gliding || swimming) {
				pitch = (float) -Math.toDegrees(Math.asin(Math.clamp(direction.y, -1, 1)));
			}

			boolean crouches = script.gait() == Gait.SNEAK || dancing && script.variant() % 3 != 1 && beat / 4 % 2 == 0;
			Pose pose = gliding ? Pose.FALL_FLYING : swimming ? Pose.SWIMMING : crouches ? Pose.CROUCHING : Pose.STANDING;
			boolean offhand = dancing && beat / (SWING_TICKS * 2) % 2 == 0;
			moments.add(new Moment(place.add(0, hop, 0), head, body, pitch, stride, pace, swing(deed, beat), offhand, swimming ? 1 : 0, pose, gliding, 0, 0));
		}

		private static double jump(int beat) {
			double part = (double) (beat % JUMP_TICKS) / JUMP_TICKS;
			return 4 * JUMP_HEIGHT * part * (1 - part);
		}

		private static float swing(Deed deed, int beat) {
			int length = deed == Deed.WAVE ? SWING_TICKS * 2 : SWING_TICKS;
			int pause = switch (deed) {
				case FIGHT -> PAUSE_TICKS;
				case CHEER -> JUMP_TICKS - SWING_TICKS;
				case DANCE -> SWING_TICKS;
				default -> 0;
			};
			int now = beat % (length + pause);
			return deed == Deed.NONE || now >= length ? 0 : (float) now / length;
		}

		private static float yawTo(Vec3 from, Vec3 to, float otherwise) {
			double x = to.x - from.x;
			double z = to.z - from.z;
			return Math.hypot(x, z) < 1.0E-6 ? otherwise : (float) Math.toDegrees(Math.atan2(-x, z));
		}

		private static float pitchTo(Vec3 from, Vec3 to) {
			return (float) -Math.toDegrees(Math.atan2(to.y - from.y, Math.hypot(to.x - from.x, to.z - from.z)));
		}
	}
}
