package io.github.wrrfsub.onetake.project;

/** @param color from or to which the picture fades, as RGB */
public record Fade(double seconds, int color) {
	public static final Fade NONE = new Fade(0, 0);

	Fade atMost(double seconds) {
		return new Fade(Math.min(seconds, this.seconds), color);
	}
}
