package io.github.wrrfsub.onetake.project;

/**
 * What is written over a shot.
 *
 * @param title or null
 * @param subtitle smaller, below the title, or null
 * @param color of the title as RGB, or null for white
 */
public record Text(String title, String subtitle, Style style, Place place, Integer color) {
	public static final Text NONE = new Text(null, null, Style.CLEAN, Place.AUTO, null);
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

		/** When texts start to appear, and how long that takes, in seconds. */
		public double delay() {
			return delay;
		}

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

		/** @return how visible texts are, from 0 to 1 */
		public double opacityAt(double second, double shotSeconds) {
			return Math.clamp(Math.min((second - delay) / fade, (shotSeconds - second) / fade), 0, 1);
		}

		/** @return how big texts are, 1 is their real size */
		public double scaleAt(double second) {
			return 1 + jump * Math.pow(Math.clamp(1 - (second - delay) / SETTLE, 0, 1), 3);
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

	public Text withTitle(String title) {
		return new Text(title, subtitle, style, place, color);
	}

	public Text withSubtitle(String subtitle) {
		return new Text(title, subtitle, style, place, color);
	}

	public Text withStyle(Style style) {
		return new Text(title, subtitle, style, place, color);
	}

	public Text withPlace(Place place) {
		return new Text(title, subtitle, style, place, color);
	}

	public Text withColor(Integer color) {
		return new Text(title, subtitle, style, place, color);
	}
}
