package io.github.wrrfsub.onetake.project;

/** How a shot starts. */
public enum Transition {
	CUT(0, 0, 0xFFFFFF),
	BLACK(0.35, 0.35, 0x000000),
	FLASH(0, 0.3, 0xFFFFFF);

	private final double before;
	private final double after;
	private final int color;

	/** @param before how long the shot before fades to the colour, in seconds */
	Transition(double before, double after, int color) {
		this.before = before;
		this.after = after;
		this.color = color;
	}

	Fade fadeBefore() {
		return new Fade(before, color);
	}

	Fade fadeAfter() {
		return new Fade(after, color);
	}
}
