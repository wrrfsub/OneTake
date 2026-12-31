package io.github.wrrfsub.onetake.editor;

/** A number that glides to where it should be, equally fast at every frame rate. */
final class Smooth {
	private static final double SECOND = 1_000_000_000;

	private final double seconds;
	private double value;
	private long last;

	/** @param seconds roughly how long it takes */
	Smooth(double seconds, double value) {
		this.seconds = seconds;
		this.value = value;
	}

	double follow(double target) {
		long now = System.nanoTime();
		double passed = Math.min(0.1, (now - last) / SECOND);
		last = now;
		value += (target - value) * (1 - Math.exp(-passed * 4 / seconds));

		if (Math.abs(target - value) < 0.001) {
			value = target;
		}

		return value;
	}

	double value() {
		return value;
	}

	void jump(double value) {
		this.value = value;
	}
}
