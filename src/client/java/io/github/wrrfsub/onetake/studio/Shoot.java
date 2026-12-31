package io.github.wrrfsub.onetake.studio;

import java.util.List;

public record Shoot(int width, int height, int fps, boolean showPlayer, boolean clearWeather, List<Frame> frames, FrameSink sink) {
	public Shoot {
		frames = List.copyOf(frames);

		if (frames.isEmpty() || !frames.getLast().captured()) {
			throw new IllegalArgumentException("A shoot has to end with a captured frame");
		}
	}

	int capturedFrames() {
		return (int) frames.stream().filter(Frame::captured).count();
	}
}
