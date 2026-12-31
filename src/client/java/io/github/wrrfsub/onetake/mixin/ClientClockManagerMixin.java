package io.github.wrrfsub.onetake.mixin;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.ClientClockManager;
import net.minecraft.core.Holder;
import net.minecraft.world.clock.ClockNetworkState;
import net.minecraft.world.clock.WorldClock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import io.github.wrrfsub.onetake.studio.FilmTime;

@Mixin(ClientClockManager.class)
abstract class ClientClockManagerMixin implements FilmTime {
	@Unique
	private final Map<Holder<WorldClock>, ServerTime> onetake$serverTimes = new HashMap<>();

	@Unique
	private boolean onetake$isFilmTime;

	@Shadow
	public abstract void handleUpdates(long gameTime, Map<Holder<WorldClock>, ClockNetworkState> updates);

	@Inject(method = "handleUpdates", at = @At("HEAD"))
	private void onetake$rememberServerTime(long gameTime, Map<Holder<WorldClock>, ClockNetworkState> updates, CallbackInfo ci) {
		if (!onetake$isFilmTime) {
			updates.forEach((clock, state) -> onetake$serverTimes.put(clock, new ServerTime(gameTime, state)));
		}
	}

	@Override
	public void onetake$show(long gameTime, Holder<WorldClock> clock, double ticks) {
		long whole = (long) Math.floor(ticks);
		onetake$isFilmTime = true;
		handleUpdates(gameTime, Map.of(clock, new ClockNetworkState(whole, (float) (ticks - whole), 0)));
		onetake$isFilmTime = false;
	}

	@Override
	public void onetake$showServerTime(long gameTime, Holder<WorldClock> clock) {
		ServerTime server = onetake$serverTimes.get(clock);

		if (server != null) {
			ClockNetworkState state = server.clock();
			long elapsed = (long) ((gameTime - server.gameTime()) * state.rate());
			handleUpdates(gameTime, Map.of(clock, new ClockNetworkState(state.totalTicks() + elapsed, state.partialTick(), state.rate())));
		}
	}
}
