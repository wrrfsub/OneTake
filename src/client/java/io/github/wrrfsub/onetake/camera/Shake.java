package io.github.wrrfsub.onetake.camera;

import net.minecraft.world.phys.Vec3;

/** The small movements of a camera that somebody holds in their hands. They are the same every time a shot is filmed. */
public final class Shake {
	private static final double DEGREES = 1.6;
	private static final double BLOCKS = 0.07;
	private static final double[] FREQUENCIES = {0.43, 0.97, 1.83, 3.1};
	private static final double[] STRENGTHS = {0.5, 0.28, 0.15, 0.07};

	private Shake() {
	}

	public static CameraPose apply(CameraPose pose, double strength, double second) {
		if (strength == 0) {
			return pose;
		}

		double angle = strength * DEGREES * pose.fov() / 60;
		double distance = strength * BLOCKS;
		Vec3 offset = new Vec3(noise(second, 1), noise(second, 2), noise(second, 3)).scale(distance);
		return new CameraPose(
				pose.position().add(offset),
				(float) (pose.yaw() + noise(second, 4) * angle),
				(float) (pose.pitch() + noise(second, 5) * angle),
				pose.fov(),
				(float) (pose.roll() + noise(second, 6) * angle * 0.6));
	}

	/** @return from -1 to 1, without jumps */
	private static double noise(double second, int channel) {
		double sum = 0;

		for (int i = 0; i < FREQUENCIES.length; i++) {
			double frequency = FREQUENCIES[i] * (1 + 0.13 * Math.sin(channel * 7.3 + i));
			sum += STRENGTHS[i] * Math.sin(2 * Math.PI * frequency * second + channel * 12.9 + i * 4.1);
		}

		return sum;
	}
}
