package io.github.wrrfsub.onetake.studio;

import net.minecraft.util.TimeSource;
import net.minecraft.util.Util;

/**
 * Replaces the clock of the game while filming, so every frame is exactly one step after the last one, no matter how
 * long it takes to render. An integrated server follows along, because it reads the same clock.
 */
final class FilmClock implements TimeSource.NanoTimeSource {
	private record State(boolean rolling, long nanos) {
	}

	private volatile State state = new State(false, 0);
	private boolean installed;

	@Override
	public long getAsLong() {
		State current = state;
		return current.rolling ? current.nanos : System.nanoTime() + current.nanos;
	}

	void start() {
		long now = Util.getNanos();
		state = new State(true, now);

		if (!installed) {
			Util.setTimeSource(this);
			installed = true;
		}
	}

	void advance(long nanos) {
		state = new State(true, state.nanos + nanos);
	}

	void stop() {
		state = new State(false, state.nanos - System.nanoTime());
	}
}
