package io.github.wrrfsub.onetake.replay;

/**
 * Something worth knowing about a replay, for people and AIs who look for the best moments.
 *
 * @param tick when it happened
 */
public record ReplayEvent(int tick, Type type, String text, double x, double y, double z) {
	public enum Type {
		MARK, CHAT, HIT, DEATH, EXPLOSION, BLOCKS, APPEARS, WORLD
	}
}
