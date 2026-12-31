package io.github.wrrfsub.onetake.replay;

import java.lang.reflect.Constructor;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.network.protocol.game.ClientboundInitializeBorderPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.world.clock.ClockNetworkState;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.entity.Entity;

import io.github.wrrfsub.onetake.mixin.PlayerInfoUpdateAccessor;

/** Describes the world the player is in with the packets a server would send to somebody who just came. */
final class Snapshot {
	private static final Constructor<?> SERVER_ENTITY = ServerEntity.class.getConstructors()[0];

	private Snapshot() {
	}

	static void people(ClientPacketListener listener, Consumer<Packet<?>> packets) {
		List<ClientboundPlayerInfoUpdatePacket.Entry> entries = listener.getOnlinePlayers().stream().map(Snapshot::entry).toList();
		ClientboundPlayerInfoUpdatePacket people = new ClientboundPlayerInfoUpdatePacket(EnumSet.of(
				ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER, ClientboundPlayerInfoUpdatePacket.Action.UPDATE_GAME_MODE,
				ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LISTED, ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME,
				ClientboundPlayerInfoUpdatePacket.Action.UPDATE_HAT), List.of());
		((PlayerInfoUpdateAccessor) people).onetake$setEntries(entries);
		packets.accept(people);
		listener.scoreboard().getPlayerTeams().forEach(team -> packets.accept(ClientboundSetPlayerTeamPacket.createAddOrModifyPacket(team, true)));
	}

	private static ClientboundPlayerInfoUpdatePacket.Entry entry(PlayerInfo player) {
		return new ClientboundPlayerInfoUpdatePacket.Entry(player.getProfile().id(), player.getProfile(), true, player.getLatency(),
				player.getGameMode(), player.getTabListDisplayName(), player.showHat(), player.getTabListOrder(), null);
	}

	/**
	 * Everything about creatures, the time and the weather. The player themself only gets how they look.
	 *
	 * @param told what the server said about the clocks of the world last
	 */
	static void state(ClientLevel level, ClientPacketListener listener, LocalPlayer player, Map<Holder<WorldClock>, ClockNetworkState> told,
			Consumer<Packet<?>> packets) {
		Map<Holder<WorldClock>, ClockNetworkState> clocks = new HashMap<>(told);
		level.dimensionType().defaultClock().ifPresent(clock -> clocks.put(clock,
				new ClockNetworkState(level.getDefaultClockTime(), 0, told.containsKey(clock) ? told.get(clock).rate() : 1)));
		packets.accept(new ClientboundSetTimePacket(level.getGameTime(), clocks));
		packets.accept(new ClientboundInitializeBorderPacket(level.getWorldBorder()));
		packets.accept(new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, level.getRainLevel(1)));
		packets.accept(new ClientboundGameEventPacket(ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE, level.getThunderLevel(1)));

		List<SynchedEntityData.DataValue<?>> looks = player.getEntityData().getNonDefaultValues();

		if (looks != null) {
			packets.accept(new ClientboundSetEntityDataPacket(player.getId(), looks));
		}

		for (Entity entity : level.entitiesForRendering()) {
			if (entity != player && entity.getId() >= 0 && !entity.isRemoved()) {
				server(level, entity).sendPairingData(null, packets::accept);
			}
		}
	}

	/** The part of the server that describes creatures to players. It only needs the creature, and wants a different interval in 26.2. */
	private static ServerEntity server(ClientLevel level, Entity entity) {
		try {
			Object interval = SERVER_ENTITY.getParameterTypes()[2] == int.class ? 1 : null;
			return (ServerEntity) SERVER_ENTITY.newInstance(null, entity, interval, false, null);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Can't describe a creature in " + level.dimension().identifier(), e);
		}
	}
}
