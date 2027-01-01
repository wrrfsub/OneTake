package io.github.wrrfsub.onetake.editor;

/** Which part of the video the timeline shows, and how big. */
final class TimeScale {
	private static final double SHORTEST_VIEW = 6;
	private static final double CLOSEST_VIEW = 0.5;
	private static final double SPACE_AT_END = 1.08;

	private final Smooth zoom = new Smooth(0.18, 1);
	private final Smooth scroll = new Smooth(0.18, 0);
	private double wantedZoom = 1;
	private double wantedScroll;
	private double anchor;
	private double left;
	private double width = 1;
	private double seconds;

	/** Has to be called every frame. @param seconds how long the video is */
	void update(double left, double width, double seconds) {
		this.left = left;
		this.width = Math.max(1, width);
		this.seconds = seconds;
		wantedZoom = Math.clamp(wantedZoom, 1, length() / CLOSEST_VIEW);
		double anchored = second(anchor);

		if (zoom.follow(wantedZoom) != wantedZoom) {
			wantedScroll = anchored - (anchor - left) / pixelsPerSecond();
			scroll.jump(wantedScroll);
		}

		wantedScroll = Math.clamp(wantedScroll, 0, Math.max(0, length() - visible()));
		scroll.follow(wantedScroll);
	}

	/** @param x where the picture stays while everything around it grows */
	void zoom(double steps, double x) {
		anchor = x;
		wantedZoom *= Math.pow(1.25, steps);
	}

	void scroll(double pixels) {
		wantedScroll += pixels / pixelsPerSecond();
	}

	/** Fills the whole width with a part of the video. */
	void show(double start, double end) {
		wantedZoom = length() / Math.max(CLOSEST_VIEW, end - start);
		zoom.jump(wantedZoom);
		wantedScroll = start;
	}

	void showAll() {
		wantedZoom = 1;
		anchor = left;
	}

	void keepVisible(double second) {
		if (second > wantedScroll + visible() || second < wantedScroll) {
			wantedScroll = second;
		}
	}

	private double length() {
		return Math.max(SHORTEST_VIEW, seconds * SPACE_AT_END);
	}

	private double visible() {
		return width / pixelsPerSecond();
	}

	double pixelsPerSecond() {
		return width / length() * zoom.value();
	}

	double start() {
		return scroll.value();
	}

	int x(double second) {
		return (int) Math.round(left + (second - scroll.value()) * pixelsPerSecond());
	}

	double second(double x) {
		return scroll.value() + (x - left) / pixelsPerSecond();
	}
}
