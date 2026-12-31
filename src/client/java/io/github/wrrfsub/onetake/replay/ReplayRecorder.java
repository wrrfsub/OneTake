package io.github.wrrfsub.onetake.replay;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.configuration.ClientboundUpdateEnabledFeaturesPacket;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.world.clock.ClockNetworkState;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.flag.FeatureFlags;

/** Records replays. Only remembers how the player came into the world while nothing is recorded. Runs on the render thread. */
public final class ReplayRecorder {
	private static final ReplayRecorder INSTANCE = new ReplayRecorder();
	private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

	private final List<Packet<?>> setup = new ArrayList<>();
	private final Map<Holder<WorldClock>, ClockNetworkState> clocks = new HashMap<>();
	private Packet<?> login;
	private Packet<?> respawn;
	private Recording recording;
	private String name;

	private ReplayRecorder() {
	}

	public static ReplayRecorder get() {
		return INSTANCE;
	}

	/** Has to be called before the game handles the packet. */
	public void notice(PacketListener listener, Packet<?> packet) {
		if (listener instanceof ClientConfigurationPacketListenerImpl) {
			noticeSetup(packet);
		} else if (listener instanceof ClientPacketListener) {
			if (packet instanceof ClientboundBundlePacket bundle) {
				for (Packet<? super ClientGamePacketListener> part : bundle.subPackets()) {
					noticeGame(part);
				}
			} else {
				noticeGame(packet);
			}
		}
	}

	private void noticeSetup(Packet<?> packet) {
		switch (packet.type().id().getPath()) {
			case "registry_data", "update_tags", "select_known_packs" -> {
				if (login != null) {
					forget();
				}

				setup.add(packet);
			}
			default -> {
			}
		}
	}

	private void noticeGame(Packet<?> packet) {
		LocalPlayer player = Minecraft.getInstance().player;

		if (packet instanceof ClientboundLoginPacket) {
			login = packet;
			respawn = null;
			return;
		}

		if (packet instanceof ClientboundSetTimePacket time) {
			clocks.putAll(time.clockUpdates());
		}

		boolean staysHere = packet instanceof ClientboundRespawnPacket back && player != null
				&& back.commonPlayerSpawnInfo().dimension() == player.level().dimension();

		if (packet instanceof ClientboundRespawnPacket && !staysHere) {
			respawn = packet;
		}

		if (recording != null && player != null && !staysHere) {
			try {
				recording.notice(packet, player);
			} catch (RuntimeException e) {
				recording.fail(e);
			}
		}
	}

	/** Forgets the world, because the player leaves it. */
	public void forget() {
		setup.clear();
		clocks.clear();
		login = null;
		respawn = null;
	}

	public boolean isRecording() {
		return recording != null;
	}

	public double seconds() {
		return recording == null ? 0 : recording.seconds();
	}

	/** The name of what is being recorded, or was recorded last. */
	public String name() {
		return name;
	}

	/** @return false if this world can't be recorded, because it's a replay */
	public boolean start(Path folder, String world) throws IOException {
		LocalPlayer player = Minecraft.getInstance().player;

		if (recording != null || player == null || login == null) {
			return recording != null;
		}

		List<Packet<?>> before = new ArrayList<>(setup);
		before.add(new ClientboundUpdateEnabledFeaturesPacket(FeatureFlags.REGISTRY.toNames(player.connection.enabledFeatures())));
		name = LocalDateTime.now().format(NAME);
		recording = new Recording(folder.resolve(name + Replay.UNFINISHED), world, before,
				respawn == null ? List.of(login) : List.of(login, respawn), clocks, player);
		return true;
	}

	/** Has to be called at the end of every tick. @return why recording stopped by itself, usually empty */
	public Optional<IOException> tick() {
		LocalPlayer player = Minecraft.getInstance().player;

		if (recording == null || player == null || Minecraft.getInstance().isPaused()) {
			return Optional.empty();
		}

		try {
			recording.tick(player);
		} catch (RuntimeException e) {
			recording.fail(e);
		}

		return Optional.ofNullable(recording.failure());
	}

	public void mark() {
		if (recording != null) {
			recording.mark(Minecraft.getInstance().player);
		}
	}

	/** @return done when the file is complete */
	public CompletableFuture<Path> stop() {
		Recording finished = recording;
		recording = null;
		return finished.finish();
	}
}
