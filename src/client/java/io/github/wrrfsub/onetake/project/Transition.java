package io.github.wrrfsub.onetake.project;

/** How a shot starts. */
public enum Transition {
	CUT(0, 0, 0xFFFFFF),
	BLACK(0.35, 0.35, 0x000000),
	FLASH(0, 0.3, 0xFFFFFF),
	/** The shot before disappears slowly. */
	DISSOLVE(0, 0, 0),
	/** The camera rushes through the cut. */
	ZOOM(0, 0, 0);

	private static final double DISSOLVE_SECONDS = 0.5;
	private static final double ZOOM_SECONDS = 0.28;
	private static final double ZOOM_AMOUNT = 0.5;

	private final double before;
	private final double after;
	private final int color;

	/** @param before how long the shot before fades to the colour, in seconds */
	Transition(double before, double after, int color) {
		this.before = before;
		this.after = after;
		this.color = color;
	}

	/** @return how much of the shot before is still visible in the picture of this one, from 0 to 1 */
	public double before(double second) {
		return this == DISSOLVE ? Math.clamp(1 - second / DISSOLVE_SECONDS, 0, 1) : 0;
	}

	public static double dissolveSeconds() {
		return DISSOLVE_SECONDS;
	}

	/**
	 * @param distance seconds from the cut, in either direction
	 * @return how much bigger the picture is, 1 is its real size
	 */
	public double zoom(double distance) {
		return this == ZOOM ? 1 + ZOOM_AMOUNT * Math.pow(Math.clamp(1 - distance / ZOOM_SECONDS, 0, 1), 3) : 1;
	}

	public static double zoomSeconds() {
		return ZOOM_SECONDS;
	}

	public static double zoomAmount() {
		return ZOOM_AMOUNT;
	}

	Fade fadeBefore() {
		return new Fade(before, color);
	}

	Fade fadeAfter() {
		return new Fade(after, color);
	}
}
