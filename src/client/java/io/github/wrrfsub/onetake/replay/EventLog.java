package io.github.wrrfsub.onetake.replay;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;

/** Notices what's worth filming while a replay is recorded. */
final class EventLog {
	private static final int MOST_EVENTS = 5000;
	private static final int DEATH = 3;
	private static final double REACH = 7;
	private static final Set<String> RARE = Set.of("lightning_bolt", "firework_rocket", "ender_dragon", "wither", "warden", "tnt");

	private final List<ReplayEvent> events = new ArrayList<>();
	private int blocks;
	private BlockPos lastBlock = BlockPos.ZERO;

	List<ReplayEvent> events() {
		return events;
	}

	void add(int tick, ReplayEvent.Type type, String text, Vec3 position) {
		if (events.size() < MOST_EVENTS) {
			events.add(new ReplayEvent(tick, type, text, position.x, position.y, position.z));
		}
	}

	/** Has to be called before the game handles the packet. */
	void notice(int tick, Packet<?> packet, ClientLevel level, LocalPlayer player) {
		switch (packet) {
			case ClientboundSystemChatPacket chat when !chat.overlay() -> add(tick, ReplayEvent.Type.CHAT, chat.content().getString(), player.position());
			case ClientboundPlayerChatPacket chat -> add(tick, ReplayEvent.Type.CHAT,
					chat.chatType().decorate(Component.literal(chat.body().content())).getString(), player.position());
			case ClientboundDamageEventPacket hit -> noticeHit(tick, hit, level);
			case ClientboundEntityEventPacket event when event.getEventId() == DEATH && event.getEntity(level) != null ->
					add(tick, ReplayEvent.Type.DEATH, name(event.getEntity(level)) + " died", event.getEntity(level).position());
			case ClientboundExplodePacket explosion -> add(tick, ReplayEvent.Type.EXPLOSION, "Explosion", explosion.center());
			case ClientboundAddEntityPacket added when RARE.contains(EntityType.getKey(added.getType()).getPath()) -> add(tick, ReplayEvent.Type.APPEARS,
					added.getType().getDescription().getString() + " appears", new Vec3(added.getX(), added.getY(), added.getZ()));
			case ClientboundRespawnPacket respawn when respawn.commonPlayerSpawnInfo().dimension() != level.dimension() ->
					add(tick, ReplayEvent.Type.WORLD, "Goes to " + respawn.commonPlayerSpawnInfo().dimension().identifier(), player.position());
			case ClientboundBlockUpdatePacket block when block.getPos().closerToCenterThan(player.position(), REACH) -> {
				blocks++;
				lastBlock = block.getPos();
			}
			default -> {
			}
		}
	}

	/** Sums up what was built or mined since the last call. */
	void sumUpBlocks(int tick) {
		if (blocks > 0) {
			add(tick, ReplayEvent.Type.BLOCKS, blocks + (blocks == 1 ? " block" : " blocks") + " changed", Vec3.atCenterOf(lastBlock));
			blocks = 0;
		}
	}

	private void noticeHit(int tick, ClientboundDamageEventPacket hit, ClientLevel level) {
		Entity victim = level.getEntity(hit.entityId());
		Entity attacker = level.getEntity(hit.sourceCauseId());

		if (victim != null && attacker != null) {
			add(tick, ReplayEvent.Type.HIT, name(attacker) + " hits " + name(victim), victim.position());
		}
	}

	private static String name(Entity entity) {
		return entity.getName().getString();
	}
}
