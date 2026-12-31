package io.github.wrrfsub.onetake.project;

/**
 * The camera moves along with somebody. At its keyframes it's exactly where the keyframes say.
 *
 * @param who the name of a player in the replay or of a performance, or {@link #PLAYER}
 * @param turns whether the camera also goes around them when they turn, so it stays behind them for example
 */
public record Follow(String who, boolean turns) {
	/** Whoever recorded the replay. */
	public static final String PLAYER = "player";
}
