package io.github.wrrfsub.onetake.replay;

import java.util.List;
import java.util.UUID;

import io.github.wrrfsub.onetake.acting.Performance;

/**
 * What a replay is about, without the replay itself.
 *
 * @param protocol the version of the language that servers speak, because other versions can't read the replay
 * @param player who recorded it, and {@code playerId} their number in the world
 * @param recorded when it was finished, in milliseconds
 */
public record ReplayInfo(String version, int protocol, String world, UUID player, String playerName, int playerId, int ticks, long recorded,
		List<ReplayEvent> events) {
	public ReplayInfo {
		events = List.copyOf(events);
	}

	public double seconds() {
		return (double) ticks / Performance.TICKS_PER_SECOND;
	}
}
