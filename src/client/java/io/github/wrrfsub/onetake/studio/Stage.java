package io.github.wrrfsub.onetake.studio;

import java.util.Optional;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.world.clock.WorldClock;

import io.github.wrrfsub.onetake.mixin.WindowInvoker;

/** Everything in the game that is changed for filming and put back afterwards. */
final class Stage implements AutoCloseable {
	private static final long TICKS_PER_DAY = 24_000;

	private final Minecraft minecraft;
	private final ClientLevel level;
	private final Shoot shoot;
	private final boolean paused;
	private final boolean pauseOnLostFocus;
	private final boolean vsync;
	private final boolean hudHidden;
	private final float rain;
	private final float thunder;
	private final Optional<Holder<WorldClock>> clock;
	private final long worldTime;

	Stage(Minecraft minecraft, Shoot shoot) {
		this.minecraft = minecraft;
		this.level = minecraft.level;
		this.shoot = shoot;
		this.paused = minecraft.gui.screen() instanceof PauseScreen;
		this.pauseOnLostFocus = minecraft.options.pauseOnLostFocus;
		this.vsync = minecraft.options.enableVsync().get();
		this.hudHidden = minecraft.gui.hud.isHidden();
		this.rain = level.getRainLevel(1);
		this.thunder = level.getThunderLevel(1);
		this.clock = level.dimensionType().defaultClock();
		this.worldTime = level.getDefaultClockTime();

		minecraft.options.pauseOnLostFocus = false;
		minecraft.options.enableVsync().set(false);
		minecraft.gui.setScreen(null);
		setHudHidden(true);
		FlawlessFrames.set(true);
	}

	void prepare(Frame frame) {
		setSize(shoot.width(), shoot.height());

		if (shoot.clearWeather()) {
			setWeather(0, 0);
		}

		frame.timeOfDay().ifPresent(this::setTimeOfDay);
	}

	@Override
	public void close() {
		FlawlessFrames.set(false);
		((WindowInvoker) (Object) minecraft.getWindow()).onetake$refreshFramebufferSize();
		minecraft.options.pauseOnLostFocus = pauseOnLostFocus;
		minecraft.options.enableVsync().set(vsync);
		setHudHidden(hudHidden);

		if (minecraft.level == level) {
			setWeather(rain, thunder);
			clock.ifPresent(holder -> filmTime().onetake$showServerTime(level.getGameTime(), holder));

			if (paused) {
				minecraft.pauseGame(false);
			}
		}
	}

	private void setSize(int width, int height) {
		Window window = minecraft.getWindow();
		window.setWidth(width);
		window.setHeight(height);
	}

	private void setHudHidden(boolean hidden) {
		if (minecraft.gui.hud.isHidden() != hidden) {
			minecraft.gui.hud.toggle();
		}
	}

	private void setWeather(float rain, float thunder) {
		level.setRainLevel(rain);
		level.setThunderLevel(thunder);
	}

	private void setTimeOfDay(double timeOfDay) {
		long day = Math.floorDiv(worldTime, TICKS_PER_DAY) * TICKS_PER_DAY;
		clock.ifPresent(holder -> filmTime().onetake$show(level.getGameTime(), holder, day + timeOfDay));
	}

	private FilmTime filmTime() {
		return (FilmTime) level.clockManager();
	}
}
