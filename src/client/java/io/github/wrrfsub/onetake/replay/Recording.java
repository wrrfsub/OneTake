package io.github.wrrfsub.onetake.replay;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.SectionPos;
import net.minecraft.core.Holder;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.configuration.ClientConfigurationPacketListener;
import net.minecraft.network.protocol.configuration.ConfigurationProtocols;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheCenterPacket;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheRadiusPacket;
import net.minecraft.network.protocol.game.GameProtocols;
import net.minecraft.world.clock.ClockNetworkState;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.github.wrrfsub.onetake.acting.Performance;
import io.github.wrrfsub.onetake.acting.Recorder;

/**
 * A replay that is being recorded. It starts with a description of the whole world around the player, and goes on with
 * everything the server says.
 */
final class Recording {
	private static final Logger LOGGER = LoggerFactory.getLogger("onetake");
	static final int CHECKPOINT_TICKS = 5 * Performance.TICKS_PER_SECOND;
	private static final long CHUNK_NANOS_PER_TICK = 6_000_000;

	private final ReplayWriter writer;
	private final ClientPacketListener listener;
	private final StreamCodec<ByteBuf, Packet<? super ClientGamePacketListener>> codec;
	private final String world;
	private final int playerId;
	private final LocalPlayer recorder;
	private final Recorder player = new Recorder();
	private final EventLog log = new EventLog();
	private final Map<String, List<Step>> others = new LinkedHashMap<>();
	private final Map<Holder<WorldClock>, ClockNetworkState> clocks;
	private final Queue<ChunkPos> missingChunks = new ArrayDeque<>();
	private int tick;
	private int problems;

	/**
	 * @param setup what the server said before the player came into the world
	 * @param worlds the packets that put the player into this world
	 * @param clocks what the server said about the time last, kept up to date by others
	 */
	Recording(Path file, String world, List<Packet<?>> setup, List<Packet<?>> worlds, Map<Holder<WorldClock>, ClockNetworkState> clocks,
			LocalPlayer player) throws IOException {
		this.writer = new ReplayWriter(file);
		this.world = world;
		this.clocks = clocks;
		this.listener = player.connection;
		this.recorder = player;
		this.playerId = player.getId();
		this.codec = GameProtocols.CLIENTBOUND_TEMPLATE.bind(RegistryFriendlyByteBuf.decorator(listener.registryAccess())).codec();

		for (Packet<?> packet : setup) {
			writer.write(0, Kind.SETUP, 0, 0, encodeSetup(packet));
		}

		worlds.forEach(packet -> write(Kind.WORLD, 0, 0, packet));
		Snapshot.people(listener, packet -> write(Kind.PEOPLE, 0, 0, packet));
		addCheckpoint(player);
		findChunks(listener.getLevel());
		this.player.record(player);
		tick = 1;
	}

	/** Has to be called before the game handles the packet. */
	void notice(Packet<?> packet, LocalPlayer player) {
		log.notice(tick, packet, listener.getLevel(), player);
		Kind.of(packet).ifPresent(kind -> {
			if (kind == Kind.WORLD) {
				missingChunks.clear();
			}

			ChunkPos chunk = chunkOf(packet);
			write(kind, chunk.x(), chunk.z(), packet);
		});
	}

	/** Has to be called at the end of every tick. */
	void tick(LocalPlayer player) {
		this.player.record(player);
		addChunks(listener.getLevel(), CHUNK_NANOS_PER_TICK);

		if (tick % Performance.TICKS_PER_SECOND == 0) {
			log.sumUpBlocks(tick);
		}

		if (tick % Step.TICKS_APART == 0) {
			noticeOthers(player);
		}

		if (tick % CHECKPOINT_TICKS == 0) {
			addCheckpoint(player);
		}

		tick++;
	}

	void mark(LocalPlayer player) {
		log.add(tick, ReplayEvent.Type.MARK, "Marked by the player", player.position());
	}

	double seconds() {
		return (double) tick / Performance.TICKS_PER_SECOND;
	}

	/** Gives up on the replay instead of the game. */
	void fail(RuntimeException reason) {
		writer.fail(new IOException("Something went wrong while recording", reason));
	}

	IOException failure() {
		return writer.failure();
	}

	CompletableFuture<Path> finish() {
		if (listener.getLevel() != null) {
			addChunks(listener.getLevel(), Long.MAX_VALUE);
		}

		log.sumUpBlocks(tick);
		return writer.finish(new ReplayInfo(SharedConstants.getCurrentVersion().name(), SharedConstants.getCurrentVersion().protocolVersion(),
				world, recorder.getUUID(), recorder.getGameProfile().name(), playerId, tick - 1, System.currentTimeMillis(), log.events()),
				player.untrimmed(), others);
	}

	private void noticeOthers(LocalPlayer player) {
		for (AbstractClientPlayer other : listener.getLevel().players()) {
			boolean isActor = other.getId() < 0;

			if (other != player && !isActor) {
				others.computeIfAbsent(other.getGameProfile().name(), name -> new ArrayList<>())
						.add(new Step(tick, rounded(other.getX()), rounded(other.getY()), rounded(other.getZ())));
			}
		}
	}

	private static double rounded(double value) {
		return Math.round(value * 100) / 100.0;
	}

	private void addCheckpoint(LocalPlayer player) {
		ChunkPos center = player.chunkPosition();
		writer.write(tick, Kind.CHECKPOINT, center.x(), center.z(), new byte[0]);
		Snapshot.state(listener.getLevel(), listener, player, clocks, packet -> write(Kind.STATE, 0, 0, packet));
	}

	private void findChunks(ClientLevel level) {
		ChunkPos center = recorder.chunkPosition();
		int radius = Minecraft.getInstance().options.getEffectiveRenderDistance() + 3;
		List<ChunkPos> chunks = new ArrayList<>();

		for (int x = center.x() - radius; x <= center.x() + radius; x++) {
			for (int z = center.z() - radius; z <= center.z() + radius; z++) {
				if (level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false) != null) {
					chunks.add(new ChunkPos(x, z));
				}
			}
		}

		chunks.sort(Comparator.comparingInt(center::distanceSquared));
		missingChunks.addAll(chunks);
		int farthest = chunks.stream().mapToInt(chunk -> Math.max(Math.abs(chunk.x() - center.x()), Math.abs(chunk.z() - center.z()))).max().orElse(radius);
		write(Kind.PEOPLE, 0, 0, new ClientboundSetChunkCacheRadiusPacket(farthest));
	}

	/** The chunks that were there at the start are added bit by bit, or the game would stop for a moment. */
	private void addChunks(ClientLevel level, long nanos) {
		long start = System.nanoTime();

		while (!missingChunks.isEmpty() && System.nanoTime() - start < nanos) {
			ChunkPos position = missingChunks.poll();
			LevelChunk chunk = level.getChunkSource().getChunk(position.x(), position.z(), ChunkStatus.FULL, false);

			if (chunk != null) {
				int now = tick;
				tick = 0;
				write(Kind.CHUNK, position.x(), position.z(), new ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), null, null));
				tick = now;
			}
		}
	}

	/** The chunk that a packet is about. Its getters have other names in 26.2, so some are read from the bytes. */
	private ChunkPos chunkOf(Packet<?> packet) {
		return switch (packet) {
			case ClientboundSetChunkCacheCenterPacket center -> new ChunkPos(center.getX(), center.getZ());
			case ClientboundForgetLevelChunkPacket forget -> forget.pos();
			case ClientboundBlockUpdatePacket block -> ChunkPos.containing(block.getPos());
			case ClientboundBlockEntityDataPacket block -> ChunkPos.containing(block.getPos());
			case ClientboundSectionBlocksUpdatePacket blocks -> {
				ChunkPos[] chunk = {new ChunkPos(0, 0)};
				blocks.runUpdates((position, state) -> chunk[0] = new ChunkPos(SectionPos.blockToSectionCoord(position.getX()),
						SectionPos.blockToSectionCoord(position.getZ())));
				yield chunk[0];
			}
			default -> new ChunkPos(0, 0);
		};
	}

	private void write(Kind kind, int x, int z, Packet<?> packet) {
		byte[] data;

		try {
			data = encode(packet);
		} catch (RuntimeException e) {
			if (problems++ == 0) {
				LOGGER.warn("OneTake can't record {}", packet.type(), e);
			}

			return;
		}

		FriendlyByteBuf bytes = new FriendlyByteBuf(Unpooled.wrappedBuffer(data));
		bytes.readVarInt();

		switch (packet.type().id().getPath()) {
			case "level_chunk_with_light" -> writer.write(tick, kind, bytes.readInt(), bytes.readInt(), data);
			case "light_update" -> writer.write(tick, kind, bytes.readVarInt(), bytes.readVarInt(), data);
			default -> writer.write(tick, kind, x, z, data);
		}
	}

	@SuppressWarnings("unchecked")
	private byte[] encode(Packet<?> packet) {
		ByteBuf buffer = Unpooled.buffer();
		codec.encode(buffer, (Packet<? super ClientGamePacketListener>) packet);
		return ByteBufUtil.getBytes(buffer);
	}

	@SuppressWarnings("unchecked")
	private static byte[] encodeSetup(Packet<?> packet) {
		ByteBuf buffer = Unpooled.buffer();
		ConfigurationProtocols.CLIENTBOUND.codec().encode(buffer, (Packet<? super ClientConfigurationPacketListener>) packet);
		return ByteBufUtil.getBytes(buffer);
	}
}
