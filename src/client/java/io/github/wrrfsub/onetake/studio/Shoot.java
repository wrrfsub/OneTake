package io.github.wrrfsub.onetake.studio;

import java.util.List;

import io.github.wrrfsub.onetake.acting.Cast;
import io.github.wrrfsub.onetake.project.Burst;
import io.github.wrrfsub.onetake.project.Weather;

/**
 * @param fps how many frames are filmed for each second of the shot
 * @param moment where in the replay the first captured frame is, in seconds, or null to stay there
 */
public record Shoot(int width, int height, int fps, boolean showPlayer, Weather weather, List<Cast.Member> cast, List<Burst> bursts, Double moment,
		List<Frame> frames, FrameSink sink) {
	public Shoot {
		cast = List.copyOf(cast);
		bursts = List.copyOf(bursts);
		frames = List.copyOf(frames);

		if (frames.isEmpty() || !frames.getLast().captured()) {
			throw new IllegalArgumentException("A shoot has to end with a captured frame");
		}
	}

	/** How much time goes by before the first captured frame. */
	double leadSeconds() {
		return frames.stream().takeWhile(frame -> !frame.captured()).mapToDouble(Frame::step).sum();
	}

	int capturedFrames() {
		return (int) frames.stream().filter(Frame::captured).count();
	}
}
