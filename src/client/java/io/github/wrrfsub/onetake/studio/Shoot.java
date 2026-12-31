package io.github.wrrfsub.onetake.studio;

import java.util.List;

import io.github.wrrfsub.onetake.acting.Cast;

/** @param fps how many frames are filmed for each second of the shot */
public record Shoot(int width, int height, int fps, boolean showPlayer, boolean clearWeather, List<Cast.Member> cast, List<Frame> frames,
		FrameSink sink) {
	public Shoot {
		cast = List.copyOf(cast);
		frames = List.copyOf(frames);

		if (frames.isEmpty() || !frames.getLast().captured()) {
			throw new IllegalArgumentException("A shoot has to end with a captured frame");
		}
	}

	int capturedFrames() {
		return (int) frames.stream().filter(Frame::captured).count();
	}
}
