package io.github.wrrfsub.onetake.studio;

import java.util.Optional;
import java.util.OptionalDouble;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.world.clock.WorldClock;

import io.github.wrrfsub.onetake.project.Weather;

/** Changes the weather and the time of day the player sees, until it's closed. */
public final class Atmosphere implements AutoCloseable {
	private static final long TICKS_PER_DAY = 24_000;

	private final ClientLevel level;
	private final float rain;
	private final float thunder;
	private final Optional<Holder<WorldClock>> clock;
	private final long worldTime;

	public Atmosphere(ClientLevel level) {
		this.level = level;
		this.rain = level.getRainLevel(1);
		this.thunder = level.getThunderLevel(1);
		this.clock = level.dimensionType().defaultClock();
		this.worldTime = level.getDefaultClockTime();
	}

	/** @param timeOfDay in ticks, or empty to keep what is shown */
	public void set(Weather weather, OptionalDouble timeOfDay) {
		switch (weather) {
			case WORLD -> setWeather(rain, thunder);
			case CLEAR -> setWeather(0, 0);
			case RAIN -> setWeather(1, 0);
			case THUNDER -> setWeather(1, 1);
		}

		long day = Math.floorDiv(worldTime, TICKS_PER_DAY) * TICKS_PER_DAY;
		timeOfDay.ifPresent(time -> clock.ifPresent(holder -> filmTime().onetake$show(level.getGameTime(), holder, day + time)));
	}

	@Override
	public void close() {
		setWeather(rain, thunder);
		clock.ifPresent(holder -> filmTime().onetake$showServerTime(level.getGameTime(), holder));
	}

	private void setWeather(float rain, float thunder) {
		level.setRainLevel(rain);
		level.setThunderLevel(thunder);
	}

	private FilmTime filmTime() {
		return (FilmTime) level.clockManager();
	}
}
