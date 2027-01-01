package io.github.wrrfsub.onetake.project;

/**
 * What is written over a shot.
 *
 * @param title or null
 * @param subtitle smaller, below the title, or null
 * @param color of the title as RGB, or null for white
 * @param start when it appears, in seconds of the shot, or null to let the style decide
 * @param end when it's gone, or null for the end of the shot
 */
public record Text(String title, String subtitle, Style style, Place place, Integer color, Double start, Double end) {
	public static final Text NONE = new Text(null, null, Style.CLEAN, Place.AUTO, null, null, null);
	public static final double MIN_SECONDS = 0.3;
	private static final double SETTLE = 0.22;

	/** How texts look and how they come into the picture. */
	public enum Style {
		CLEAN(0.4, 0.5, 0),
		PIXEL(0.3, 0.12, 0.9),
		CAPTION(0.05, 0.1, -0.25);

		private final double delay;
		private final double fade;
		private final double jump;

		/** @param jump how much bigger they are at first, before they fall into place */
		Style(double delay, double fade, double jump) {
			this.delay = delay;
			this.fade = fade;
			this.jump = jump;
		}

		/** How long texts need to appear, in seconds. */
		public double fade() {
			return fade;
		}

		public double jump() {
			return jump;
		}

		/** How long texts need to fall into place, in seconds. */
		public double settle() {
			return SETTLE;
		}
	}

	/** Where texts are. Captions are at the bottom by default, everything else is in the middle. */
	public enum Place {
		AUTO, TOP, MIDDLE, BOTTOM
	}

	/** Empty texts are no texts. */
	public Text {
		title = title == null || title.isBlank() ? null : title.strip();
		subtitle = subtitle == null || subtitle.isBlank() ? null : subtitle.strip();
		style = style == null ? Style.CLEAN : style;
		place = place == null ? Place.AUTO : place;
	}

	public boolean isEmpty() {
		return title == null && subtitle == null;
	}

	/** When the text starts to appear in a shot of this length, in seconds. */
	public double startIn(double shotSeconds) {
		return Math.clamp(start == null ? style.delay : start, 0, Math.max(0, shotSeconds - MIN_SECONDS));
	}

	/** When the text is gone. */
	public double endIn(double shotSeconds) {
		double earliest = startIn(shotSeconds) + MIN_SECONDS;
		return end == null ? Math.max(earliest, shotSeconds) : Math.clamp(end, earliest, Math.max(earliest, shotSeconds));
	}

	/** @return how visible the text is, from 0 to 1 */
	public double opacityAt(double second, double shotSeconds) {
		double shown = Math.min(second - startIn(shotSeconds), endIn(shotSeconds) - second);
		return Math.clamp(shown / style.fade, 0, 1);
	}

	/** @return how big the text is, 1 is its real size */
	public double scaleAt(double second, double shotSeconds) {
		return 1 + style.jump * Math.pow(Math.clamp(1 - (second - startIn(shotSeconds)) / SETTLE, 0, 1), 3);
	}

	/** The same text in a shot that starts later by some seconds. */
	Text later(double seconds) {
		return new Text(title, subtitle, style, place, color, start == null ? null : Double.valueOf(Math.max(0, start - seconds)),
				end == null ? null : Double.valueOf(Math.max(MIN_SECONDS, end - seconds)));
	}

	/** @param start and {@code end} null to let the style and the shot decide */
	public Text withTimes(Double start, Double end) {
		return new Text(title, subtitle, style, place, color, start, end);
	}

	public Text withTitle(String title) {
		return new Text(title, subtitle, style, place, color, start, end);
	}

	public Text withSubtitle(String subtitle) {
		return new Text(title, subtitle, style, place, color, start, end);
	}

	public Text withStyle(Style style) {
		return new Text(title, subtitle, style, place, color, start, end);
	}

	public Text withPlace(Place place) {
		return new Text(title, subtitle, style, place, color, start, end);
	}

	public Text withColor(Integer color) {
		return new Text(title, subtitle, style, place, color, start, end);
	}
}
