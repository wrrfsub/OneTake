package io.github.wrrfsub.onetake.project;

/**
 * How fast time goes by in the world during a shot: 1 is normal, 0 stands still. Between the start and the end, it
 * changes evenly.
 */
public record Pace(double start, double end) {
	public static final Pace NORMAL = new Pace(1, 1);
	public static final double MAX = 8;

	public boolean isSteady() {
		return start == end;
	}

	/** @return how fast it is after a part of the shot */
	public double at(double second, double shotSeconds) {
		return start + (end - start) * Math.clamp(second / shotSeconds, 0, 1);
	}

	/** @return how much time has gone by in the world after a part of the shot, in seconds */
	public double worldSecond(double second, double shotSeconds) {
		return second * (start + at(second, shotSeconds)) / 2;
	}

	/** The opposite of {@link #worldSecond}. */
	public double second(double worldSecond, double shotSeconds) {
		double gain = (end - start) / shotSeconds;
		double root = start + Math.sqrt(Math.max(0, start * start + 2 * gain * worldSecond));
		return root == 0 ? 0 : 2 * worldSecond / root;
	}

	/** The part of the shot before a cut. */
	Pace before(double second, double shotSeconds) {
		return new Pace(start, at(second, shotSeconds));
	}

	Pace after(double second, double shotSeconds) {
		return new Pace(at(second, shotSeconds), end);
	}
}
