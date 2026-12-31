package io.github.wrrfsub.onetake.studio;

import net.minecraft.core.Holder;
import net.minecraft.world.clock.ClockNetworkState;
import net.minecraft.world.clock.WorldClock;

/** Lets a film have its own time of day. Implemented by the clock manager of the client. */
public interface FilmTime {
	/** What the server said about a clock, and in which game tick. */
	record ServerTime(long gameTime, ClockNetworkState clock) {
	}

	void onetake$show(long gameTime, Holder<WorldClock> clock, double ticks);

	/** Shows the time of the server again, as if nothing had happened. */
	void onetake$showServerTime(long gameTime, Holder<WorldClock> clock);
}
