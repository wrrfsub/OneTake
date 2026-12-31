package io.github.wrrfsub.onetake.studio;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.multiplayer.ClientLevel;

/** Everything in the game that is changed for filming and put back afterwards. */
final class Stage implements AutoCloseable {
	private final Minecraft minecraft;
	private final ClientLevel level;
	private final Shoot shoot;
	private final boolean paused;
	private final boolean pauseOnLostFocus;
	private final boolean vsync;
	private final Atmosphere atmosphere;

	/** @param keepScreen whether the open screen stays, because it shows what is filmed */
	Stage(Minecraft minecraft, Shoot shoot, boolean keepScreen) {
		this.minecraft = minecraft;
		this.level = minecraft.level;
		this.shoot = shoot;
		this.paused = minecraft.gui.screen() instanceof PauseScreen;
		this.pauseOnLostFocus = minecraft.options.pauseOnLostFocus;
		this.vsync = minecraft.options.enableVsync().get();
		this.atmosphere = new Atmosphere(level);

		minecraft.options.pauseOnLostFocus = false;
		minecraft.options.enableVsync().set(false);

		if (!keepScreen) {
			minecraft.gui.setScreen(null);
		}

		FlawlessFrames.set(true);
	}

	void prepare(Frame frame) {
		atmosphere.set(shoot.clearWeather(), frame.timeOfDay());
	}

	@Override
	public void close() {
		FlawlessFrames.set(false);
		minecraft.options.pauseOnLostFocus = pauseOnLostFocus;
		minecraft.options.enableVsync().set(vsync);

		if (minecraft.level == level) {
			atmosphere.close();

			if (paused) {
				minecraft.pauseGame(false);
			}
		}
	}
}
