package io.github.wrrfsub.onetake.scene;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

public final class Creatures {
	private static final int MAX_KINDS = 15;

	private Creatures() {
	}

	/** Every kind of creature in the loaded world, with the place of the nearest one. Actors have negative numbers and don't count. */
	public static String describe(ClientLevel level, LocalPlayer player) {
		Map<String, List<Entity>> kinds = new TreeMap<>();

		for (Entity entity : level.entitiesForRendering()) {
			if (entity instanceof LivingEntity && entity != player && entity.getId() >= 0 && !entity.isInvisible()) {
				kinds.computeIfAbsent(entity.getType().toShortString(), kind -> new ArrayList<>()).add(entity);
			}
		}

		if (kinds.isEmpty()) {
			return "none";
		}

		return kinds.entrySet().stream()
				.sorted(Comparator.comparingInt(kind -> -kind.getValue().size()))
				.limit(MAX_KINDS)
				.map(kind -> kind.getValue().size() + " " + kind.getKey() + " (nearest at " + nearest(kind.getValue(), player) + ")")
				.collect(Collectors.joining(", "));
	}

	private static String nearest(List<Entity> entities, LocalPlayer player) {
		Entity nearest = entities.stream().min(Comparator.comparingDouble(player::distanceToSqr)).orElseThrow();
		return PathInspector.format(nearest.blockPosition());
	}
}
