package io.github.wrrfsub.onetake.editor;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import io.github.wrrfsub.onetake.camera.CameraPose;

/** A camera the player flies through the world. */
final class FreeCamera {
	static final double SLOWEST = 0.1;
	static final double FASTEST = 10;
	private static final double SPEED = 9;
	private static final double FAST = 4;
	private static final double DEGREES_PER_PIXEL = 0.14;
	private static final double FLY_SMOOTHNESS = 0.12;
	private static final double TURN_SMOOTHNESS = 0.03;
	private static final double LEAN_DEGREES_PER_SECOND = 45;

	private CameraPose pose = new CameraPose(Vec3.ZERO, 0, 0, 60);
	private float yaw;
	private float pitch;
	private Vec3 velocity = Vec3.ZERO;
	private double leaning;
	private double speed = 1;

	CameraPose pose() {
		return pose;
	}

	void moveTo(CameraPose pose) {
		this.pose = pose;
		yaw = pose.yaw();
		pitch = pose.pitch();
		velocity = Vec3.ZERO;
		leaning = 0;
	}

	void zoom(float fov) {
		pose = new CameraPose(pose.position(), pose.yaw(), pose.pitch(), fov, pose.roll());
	}

	void setRoll(double roll) {
		pose = new CameraPose(pose.position(), pose.yaw(), pose.pitch(), pose.fov(), (float) Mth.clamp(roll, -180, 180));
	}

	void turn(double pixelsX, double pixelsY) {
		double precision = DEGREES_PER_PIXEL * pose.fov() / 60;
		yaw = (float) (yaw + pixelsX * precision);
		pitch = (float) Mth.clamp(pitch + pixelsY * precision, -89.9, 89.9);
	}

	double speed() {
		return speed;
	}

	void setSpeed(double speed) {
		this.speed = Mth.clamp(speed, SLOWEST, FASTEST);
	}

	void changeSpeed(double steps) {
		setSpeed(speed * Math.pow(1.25, steps));
	}

	/**
	 * @param direction x to the right, y up and z forward, from -1 to 1
	 * @param lean 1 to lean to the right, -1 to the left
	 */
	void fly(Vec3 direction, int lean, boolean fast, double seconds) {
		float turning = (float) (1 - Math.exp(-seconds / TURN_SMOOTHNESS));
		float newYaw = pose.yaw() + (yaw - pose.yaw()) * turning;
		float newPitch = pose.pitch() + (pitch - pose.pitch()) * turning;
		double angle = Math.toRadians(newYaw);
		Vec3 right = new Vec3(-Math.cos(angle), 0, -Math.sin(angle));
		Vec3 wanted = right.scale(direction.x).add(pose.direction().scale(direction.z)).add(0, direction.y, 0)
				.normalize().scale(SPEED * speed * (fast ? FAST : 1));
		velocity = velocity.lerp(wanted, 1 - Math.exp(-seconds / FLY_SMOOTHNESS));
		leaning += (lean * LEAN_DEGREES_PER_SECOND - leaning) * (1 - Math.exp(-seconds / FLY_SMOOTHNESS));
		float roll = (float) Mth.clamp(pose.roll() + leaning * seconds, -180, 180);
		pose = new CameraPose(pose.position().add(velocity.scale(seconds)), newYaw, newPitch, pose.fov(), roll);
	}
}
