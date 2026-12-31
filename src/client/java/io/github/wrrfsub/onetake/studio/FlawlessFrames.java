package io.github.wrrfsub.onetake.studio;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The FREX convention for recording mods. While it's on, Sodium builds every chunk before it draws a frame and Dynamic
 * FPS doesn't slow down a game in the background.
 */
public final class FlawlessFrames implements Consumer<Function<String, Consumer<Boolean>>> {
	private static final List<Consumer<Boolean>> SWITCHES = new CopyOnWriteArrayList<>();

	@Override
	public void accept(Function<String, Consumer<Boolean>> provider) {
		SWITCHES.add(provider.apply("onetake"));
	}

	static void set(boolean active) {
		SWITCHES.forEach(flawless -> flawless.accept(active));
	}
}
