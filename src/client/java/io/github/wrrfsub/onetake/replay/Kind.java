package io.github.wrrfsub.onetake.replay;

import java.util.Optional;
import java.util.Set;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;

/** What a part of a replay does when it's played. The order is part of the file format. */
enum Kind {
	/** Registries and tags, from before the player was in the world. */
	SETUP,
	/** Puts the player into another world. */
	WORLD,
	/** The chunk the player is in. */
	CENTER,
	/** A whole chunk, or that it's gone. */
	CHUNK,
	/** Changes one or more blocks of a chunk. */
	BLOCKS,
	/** Names, skins and teams. */
	PEOPLE,
	/** Everything about creatures, the time and the weather. */
	STATE,
	/** Sounds and particles, which don't matter when they are over. */
	MOMENTARY,
	/** After this comes everything there is to know about creatures, the time and the weather. */
	CHECKPOINT;

	private static final Set<String> STATES = Set.of("add_entity", "animate", "swing_animation", "damage_event", "entity_event",
			"entity_position_sync", "hurt_animation", "initialize_border", "set_border_center", "set_border_lerp_size", "set_border_size",
			"move_entity_pos", "move_entity_pos_rot", "move_entity_rot", "move_minecart_along_track", "projectile_power", "remove_entities",
			"remove_mob_effect", "rotate_head", "set_entity_data", "set_entity_link", "set_entity_motion", "set_equipment", "set_passengers",
			"set_time", "take_item_entity", "teleport_entity", "update_attributes", "update_mob_effect", "chunks_biomes", "set_chunk_cache_radius");
	private static final Set<ClientboundGameEventPacket.Type> WEATHER = Set.of(ClientboundGameEventPacket.START_RAINING,
			ClientboundGameEventPacket.STOP_RAINING, ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE);

	/** @return empty for packets that only matter to the player who gets them, like the inventory */
	static Optional<Kind> of(Packet<?> packet) {
		String name = packet.type().id().getPath();

		return Optional.ofNullable(switch (name) {
			case "login", "respawn" -> WORLD;
			case "set_chunk_cache_center" -> CENTER;
			case "level_chunk_with_light", "forget_level_chunk" -> CHUNK;
			case "block_update", "section_blocks_update", "block_entity_data", "light_update" -> BLOCKS;
			case "player_info_update", "set_player_team", "map_item_data" -> PEOPLE;
			case "sound", "sound_entity", "stop_sound", "level_event", "level_particles", "explode", "block_event", "block_destruction",
					"add_transient_block" -> MOMENTARY;
			case "game_event" -> WEATHER.contains(((ClientboundGameEventPacket) packet).getEvent()) ? STATE : null;
			default -> STATES.contains(name) ? STATE : null;
		});
	}
}
