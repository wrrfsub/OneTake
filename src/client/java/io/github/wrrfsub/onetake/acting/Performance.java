package io.github.wrrfsub.onetake.acting;

import java.util.List;
import java.util.Map;

import com.google.gson.JsonElement;
import net.minecraft.world.entity.EquipmentSlot;

/**
 * The recorded movement of a player.
 *
 * @param moments one for each tick, at least one
 * @param outfits what they wear and hold, as the game writes items to JSON
 * @param skin or null for the skin of the player
 * @param vanishes whether they are gone after the end
 */
public record Performance(List<Moment> moments, List<Map<EquipmentSlot, JsonElement>> outfits, Skin skin, boolean vanishes) {
	public static final int TICKS_PER_SECOND = 20;
	public static final int MAX_TICKS = 5 * 60 * TICKS_PER_SECOND;

	public Performance {
		moments = List.copyOf(moments);
		outfits = List.copyOf(outfits);

		int known = outfits.size();

		if (moments.isEmpty() || moments.stream().anyMatch(moment -> moment.outfit() < 0 || moment.outfit() >= known)) {
			throw new IllegalArgumentException("Impossible performance");
		}
	}

	public double seconds() {
		return (double) (moments.size() - 1) / TICKS_PER_SECOND;
	}

	/** Before the start and after the end, they stand still. */
	public Moment at(double second) {
		double tick = Math.clamp(second * TICKS_PER_SECOND, 0, moments.size() - 1);
		int before = (int) tick;
		int after = Math.min(before + 1, moments.size() - 1);
		return moments.get(before).towards(moments.get(after), (float) (tick - before));
	}

	/** Without the time at the start and the end in which nothing happens, apart from a short moment. */
	Performance trimmed() {
		int start = 0;
		int end = moments.size() - 1;

		while (start < end && moments.get(start).isStill(moments.get(start + 1))) {
			start++;
		}

		while (end > start && moments.get(end).isStill(moments.get(end - 1))) {
			end--;
		}

		int margin = TICKS_PER_SECOND / 4;
		return new Performance(moments.subList(Math.max(0, start - margin), Math.min(moments.size(), end + margin + 1)), outfits, skin, vanishes);
	}
}
