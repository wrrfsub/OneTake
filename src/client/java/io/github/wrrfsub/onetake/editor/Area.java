package io.github.wrrfsub.onetake.editor;

/** A rectangle on the screen. */
record Area(int x, int y, int width, int height) {
	int right() {
		return x + width;
	}

	int bottom() {
		return y + height;
	}

	boolean contains(double pointX, double pointY) {
		return pointX >= x && pointX < right() && pointY >= y && pointY < bottom();
	}

	Area inset(int margin) {
		return new Area(x + margin, y + margin, width - 2 * margin, height - 2 * margin);
	}

	/** The largest rectangle with the given shape in the middle of this one. */
	Area fit(double aspect) {
		int fittedWidth = Math.min(width, (int) Math.round(height * aspect));
		int fittedHeight = Math.min(height, (int) Math.round(width / aspect));
		return new Area(x + (width - fittedWidth) / 2, y + (height - fittedHeight) / 2, fittedWidth, fittedHeight);
	}
}
