package io.github.wrrfsub.onetake.replay;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ClientRegistryLayer;
import net.minecraft.client.multiplayer.CommonListenerCookie;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.client.telemetry.TelemetryEventSender;
import net.minecraft.client.telemetry.WorldSessionTelemetryManager;
import net.minecraft.network.PacketListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.configuration.ClientConfigurationPacketListener;
import net.minecraft.network.protocol.configuration.ClientboundFinishConfigurationPacket;
import net.minecraft.network.protocol.configuration.ConfigurationProtocols;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.GameProtocols;
import net.minecraft.server.ServerLinks;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.github.wrrfsub.onetake.acting.Actor;
import io.github.wrrfsub.onetake.acting.Moment;
import io.github.wrrfsub.onetake.acting.Performance;

/** The world of a replay. It has no server, so nothing happens that isn't in the replay. Runs on the render thread. */
public final class ReplayWorld {
	private static final Logger LOGGER = LoggerFactory.getLogger("onetake");
	private static final int CAMERA_ID = -6_999_999;
	/** So many ticks before a place in the replay, everything moves normally again after a jump. */
	private static final int LIVELY_TICKS = Performance.TICKS_PER_SECOND;
	private static final float SLOWEST_TICKS_PER_SECOND = 1;
	private static ReplayWorld current;

	private final Minecraft minecraft;
	private final Replay replay;
	private final List<Replay.Part> parts;
	private final ClientPacketListener listener;
	private final StreamCodec<ByteBuf, Packet<? super ClientGamePacketListener>> codec;
	/** For each tick with such a part, its index. */
	private final NavigableMap<Integer, Integer> checkpoints = new TreeMap<>();
	private final NavigableMap<Integer, Integer> worlds = new TreeMap<>();
	private final NavigableMap<Integer, Integer> centers = new TreeMap<>();
	/** Everything that happened to a chunk, for each part that starts a world. */
	private final Map<Integer, Map<Long, List<Integer>>> chunks = new HashMap<>();
	private Actor actor;
	private int next;
	private int tick;
	private boolean playing;
	private int problems;

	private ReplayWorld(Minecraft minecraft, Replay replay) {
		this.minecraft = minecraft;
		this.replay = replay;
		this.parts = replay.parts();
		this.listener = join();
		this.codec = GameProtocols.CLIENTBOUND_TEMPLATE.bind(RegistryFriendlyByteBuf.decorator(listener.registryAccess())).codec();
		int world = -1;

		for (int i = 0; i < parts.size(); i++) {
			Replay.Part part = parts.get(i);

			switch (part.kind()) {
				case CHECKPOINT -> checkpoints.put(part.tick(), i);
				case CENTER -> centers.put(part.tick(), i);
				case WORLD -> {
					worlds.put(part.tick(), i);
					world = i;
					chunks.put(world, new HashMap<>());
				}
				case CHUNK, BLOCKS -> chunks.get(world).computeIfAbsent(ChunkPos.pack(part.x(), part.z()), chunk -> new ArrayList<>()).add(i);
				default -> {
				}
			}
		}
	}

	/** Leaves the world the player is in, and goes into the one of the replay. */
	public static ReplayWorld open(Replay replay) {
		Minecraft minecraft = Minecraft.getInstance();

		if (ReplayRecorder.get().isRecording()) {
			ReplayRecorder.get().stop();
		}

		if (minecraft.level != null) {
			minecraft.disconnectFromWorld(Component.translatable("onetake.replay.opening"));
		}

		ReplayRecorder.get().forget();
		current = new ReplayWorld(minecraft, replay);
		current.start();

		if (current.actor == null) {
			current.close();
			throw new IllegalStateException("The replay has no world");
		}

		return current;
	}

	/** The replay the player is in. */
	public static Optional<ReplayWorld> current() {
		if (current != null && current.actor != null && (Minecraft.getInstance().getConnection() != current.listener || current.level() == null)) {
			current.close();
		}

		return Optional.ofNullable(current);
	}

	private void close() {
		current = null;

		try {
			replay.close();
		} catch (IOException e) {
			LOGGER.warn("OneTake can't close the replay", e);
		}
	}

	/** Goes through everything a client does before it's in a world. */
	private ClientPacketListener join() {
		ReplayConnection connection = new ReplayConnection();
		ClientConfigurationPacketListenerImpl configuration = new ClientConfigurationPacketListenerImpl(minecraft, connection, new CommonListenerCookie(
				new LevelLoadTracker(), minecraft.getGameProfile(),
				new WorldSessionTelemetryManager(TelemetryEventSender.DISABLED, false, null, null, UUID.randomUUID()),
				ClientRegistryLayer.createRegistryAccess().compositeAccess(), FeatureFlags.DEFAULT_FLAGS, null, null, new TitleScreen(), Map.of(), null,
				Map.of(), ServerLinks.EMPTY, new HashMap<>(), true));
		connection.setupInboundProtocol(ConfigurationProtocols.CLIENTBOUND, configuration);
		connection.setupOutboundProtocol(ConfigurationProtocols.SERVERBOUND);

		for (Replay.Part part : parts) {
			if (part.kind() == Kind.SETUP) {
				handle(part, configuration, ConfigurationProtocols.CLIENTBOUND.codec());
			}
		}

		ClientboundFinishConfigurationPacket.INSTANCE.handle((ClientConfigurationPacketListener) configuration);
		return (ClientPacketListener) connection.getPacketListener();
	}

	private void start() {
		playUntil(0, true, true);
		new ClientboundGameEventPacket(ClientboundGameEventPacket.LEVEL_CHUNKS_LOAD_START, 0).handle(listener);
		freeze();
	}

	public Replay replay() {
		return replay;
	}

	public ReplayInfo info() {
		return replay.info();
	}

	/** False only while the replay is being opened. */
	public boolean isInWorld() {
		return actor != null;
	}

	/** Where in the replay the picture is, in seconds. */
	public double second() {
		return Math.max(0, tick - 1 + minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false)) / Performance.TICKS_PER_SECOND;
	}

	public boolean isPlaying() {
		return playing && tick < info().ticks();
	}

	/** @param speed how fast time goes by, 1 is normal */
	public void play(double speed) {
		playing = speed > 0;
		level().tickRateManager().setTickRate(Math.max(SLOWEST_TICKS_PER_SECOND, (float) (speed * Performance.TICKS_PER_SECOND)));
		freeze();
	}

	public void pause() {
		playing = false;
		freeze();
	}

	private void freeze() {
		level().tickRateManager().setFrozen(!playing);
	}

	private ClientLevel level() {
		return listener.getLevel();
	}

	/** Has to be called at the start of every tick of the game. */
	public void tick() {
		if (isPlaying()) {
			tick++;
			playUntil(tick, true, true);
		}
	}

	/** Brings the invisible player along with the camera, because the game only shows small things like smoke close to the player. */
	public void follow(Vec3 camera) {
		minecraft.player.setPos(camera.subtract(0, minecraft.player.getEyeHeight(), 0));
		minecraft.player.setDeltaMovement(Vec3.ZERO);
	}

	/** Has to be called before each picture. */
	public void showPlayer() {
		if (actor == null) {
			return;
		}

		actor.show(second(), minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false));
	}

	/** Where the player who recorded the replay is. */
	public Moment playerAt(double second) {
		return replay.player().at(second);
	}

	/** @param second can be before the start, then the first moment lasts longer */
	public void seek(double second) {
		int wanted = Math.min((int) Math.round(second * Performance.TICKS_PER_SECOND), info().ticks());
		int target = Math.max(0, wanted);

		if (wanted == tick) {
			return;
		}

		int checkpoint = checkpoints.floorKey(target);
		boolean jumps = target < tick || checkpoint > tick;

		if (jumps) {
			jump(checkpoint, target);
		} else {
			tick = Math.max(0, tick) + 1;
		}

		catchUp(target, !jumps);
		tick = wanted;
		freeze();
	}

	/** Goes back or far ahead. After this, creatures are where they are at the checkpoint, and chunks are like they are at the target. */
	private void jump(int checkpoint, int target) {
		int before = Math.max(0, tick);
		int world = worlds.floorEntry(target).getValue();
		int worldBefore = worlds.floorEntry(before).getValue();

		if (world != worldBefore) {
			play(parts.get(world));
			chunks.get(worldBefore).keySet().stream().map(ChunkPos::unpack).filter(this::isLoaded)
					.forEach(chunk -> new ClientboundForgetLevelChunkPacket(chunk).handle(listener));
			new ClientboundGameEventPacket(ClientboundGameEventPacket.LEVEL_CHUNKS_LOAD_START, 0).handle(listener);
		}

		if (target > before) {
			for (int i = next; i < parts.size() && parts.get(i).tick() <= checkpoint; i++) {
				if (parts.get(i).kind() == Kind.PEOPLE) {
					play(parts.get(i));
				}
			}
		}

		clearCreatures();
		moveCenter(target);
		restoreChunks(chunks.get(world), Math.min(before, target), Math.max(before, target), target);

		next = checkpoint < worlds.floorKey(target) ? world + 1 : checkpoints.get(checkpoint);
		tick = parts.get(next).tick();
	}

	private void clearCreatures() {
		List<Integer> ids = new ArrayList<>();

		for (Entity entity : level().entitiesForRendering()) {
			if (entity != minecraft.player && entity != actor) {
				ids.add(entity.getId());
			}
		}

		actor.stopRiding();
		ids.forEach(id -> level().removeEntity(id, Entity.RemovalReason.DISCARDED));
		minecraft.particleEngine.clearParticles();
	}

	private void moveCenter(int target) {
		Map.Entry<Integer, Integer> center = centers.floorEntry(target);
		Replay.Part part = parts.get(center == null || center.getKey() < worlds.floorKey(target) ? checkpoints.floorEntry(target).getValue() : center.getValue());
		level().getChunkSource().updateViewCenter(part.x(), part.z());
	}

	/** Repairs only the chunks that changed between two ticks, because the game has to build new pictures of every chunk it gets. */
	private void restoreChunks(Map<Long, List<Integer>> history, int from, int to, int target) {
		history.forEach((chunk, indices) -> {
			ChunkPos position = ChunkPos.unpack(chunk);
			int whole = -1;
			boolean changed = !isLoaded(position);

			for (int index : indices) {
				Replay.Part part = parts.get(index);
				changed |= part.tick() > from && part.tick() <= to;

				if (part.tick() <= target && part.kind() == Kind.CHUNK) {
					whole = index;
				}
			}

			if (!changed) {
				return;
			}

			if (whole < 0) {
				new ClientboundForgetLevelChunkPacket(position).handle(listener);
				return;
			}

			for (int index : indices) {
				if (index >= whole && parts.get(index).tick() <= target) {
					play(parts.get(index));
				}
			}
		});
	}

	private boolean isLoaded(ChunkPos chunk) {
		return level().getChunkSource().getChunk(chunk.x(), chunk.z(), ChunkStatus.FULL, false) != null;
	}

	/** Plays quickly up to a tick. */
	private void catchUp(int target, boolean withChunks) {
		for (; tick <= target; tick++) {
			boolean lively = target - tick < LIVELY_TICKS;
			playUntil(tick, lively, withChunks);

			if (lively) {
				level().tickRateManager().setFrozen(false);
				level().tickEntities();
				minecraft.particleEngine.tick();
			}
		}
	}

	private void playUntil(int last, boolean withMomentary, boolean withChunks) {
		for (; next < parts.size() && parts.get(next).tick() <= last; next++) {
			Replay.Part part = parts.get(next);

			boolean wanted = switch (part.kind()) {
				case CENTER, CHUNK, BLOCKS -> withChunks;
				case MOMENTARY -> withMomentary;
				case WORLD, PEOPLE, STATE -> true;
				case SETUP, CHECKPOINT -> false;
			};

			if (wanted) {
				play(part);
			}
		}
	}

	private void play(Replay.Part part) {
		handle(part, listener, codec);

		if (part.kind() == Kind.WORLD) {
			enter();
		}
	}

	/** The player who watches is an invisible camera, and somebody else plays the one who recorded it. */
	private void enter() {
		Moment start = replay.player().at((double) tick / Performance.TICKS_PER_SECOND);
		minecraft.gameMode.setLocalMode(GameType.SPECTATOR);
		minecraft.player.snapTo(start.position(), start.yaw(), start.pitch());
		actor = Actor.of(level(), info().player(), info().playerName(), replay.player(), info().playerId());
		level().addEntity(actor);
	}

	@SuppressWarnings("unchecked")
	private <T extends PacketListener> void handle(Replay.Part part, T target, StreamCodec<ByteBuf, Packet<? super T>> language) {
		try {
			Packet<? super T> packet = language.decode(Unpooled.wrappedBuffer(replay.read(part)));

			if (packet instanceof ClientboundLoginPacket login) {
				packet = (Packet<? super T>) (isInWorld() ? new ClientboundRespawnPacket(login.commonPlayerSpawnInfo(), (byte) 0) : withPlayer(login));
			}

			((Packet<T>) packet).handle(target);
		} catch (IOException | RuntimeException e) {
			if (problems++ == 0) {
				LOGGER.warn("OneTake can't play a part of the replay at {} s", (double) part.tick() / Performance.TICKS_PER_SECOND, e);
			}
		}
	}

	private static ClientboundLoginPacket withPlayer(ClientboundLoginPacket login) {
		return new ClientboundLoginPacket(CAMERA_ID, login.hardcore(), login.levels(), login.maxPlayers(), login.chunkRadius(), login.simulationDistance(),
				login.reducedDebugInfo(), login.showDeathScreen(), login.doLimitedCrafting(), login.commonPlayerSpawnInfo(), false, false);
	}
}
