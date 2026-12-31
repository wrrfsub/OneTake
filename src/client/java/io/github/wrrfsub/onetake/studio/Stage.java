package io.github.wrrfsub.onetake.studio;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.multiplayer.ClientLevel;

import io.github.wrrfsub.onetake.acting.Cast;
import io.github.wrrfsub.onetake.replay.ReplayWorld;

/** Everything in the game that is changed for filming and put back afterwards. */
final class Stage implements AutoCloseable {
	private final Minecraft minecraft;
	private final ClientLevel level;
	private final Shoot shoot;
	private final boolean paused;
	private final boolean pauseOnLostFocus;
	private final boolean vsync;
	private final Atmosphere atmosphere;
	private final Cast cast;
	private final Bursts bursts;
	private final Particles particles;
	private final ReplayWorld replay;
	private final double replaySecond;

	/** @param keepScreen whether the open screen stays, because it shows what is filmed */
	Stage(Minecraft minecraft, Shoot shoot, boolean keepScreen) {
		this.minecraft = minecraft;
		this.shoot = shoot;
		this.replay = ReplayWorld.current().orElse(null);
		this.replaySecond = replay == null ? 0 : replay.second();

		if (replay != null) {
			replay.seek((shoot.moment() == null ? replaySecond : shoot.moment()) - shoot.leadSeconds());
			replay.play(1);
		}

		this.level = minecraft.level;
		this.paused = minecraft.gui.screen() instanceof PauseScreen;
		this.pauseOnLostFocus = minecraft.options.pauseOnLostFocus;
		this.vsync = minecraft.options.enableVsync().get();
		this.atmosphere = new Atmosphere(level);
		this.cast = new Cast(level);
		this.bursts = new Bursts(level);
		this.particles = new Particles();

		minecraft.options.pauseOnLostFocus = false;
		minecraft.options.enableVsync().set(false);

		if (!keepScreen) {
			minecraft.gui.setScreen(null);
		}

		minecraft.particleEngine.clearParticles();
		FlawlessFrames.set(true);
	}

	void prepare(Frame frame) {
		atmosphere.set(shoot.weather(), frame.timeOfDay());
	}

	/** Has to be called after the world has moved on for this frame. */
	void placeCast(Frame frame) {
		cast.show(shoot.cast(), frame.worldSecond());

		if (frame.captured()) {
			bursts.show(shoot.bursts(), frame.second());
		}
	}

	@Override
	public void close() {
		FlawlessFrames.set(false);
		particles.close();
		minecraft.options.pauseOnLostFocus = pauseOnLostFocus;
		minecraft.options.enableVsync().set(vsync);

		if (minecraft.level == level) {
			atmosphere.close();
			cast.close();
			bursts.close();

			if (paused) {
				minecraft.pauseGame(false);
			}
		}

		if (replay != null && ReplayWorld.current().filter(replay::equals).isPresent()) {
			replay.pause();
			replay.seek(replaySecond);
		}
	}
}
