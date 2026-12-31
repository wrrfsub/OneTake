package io.github.wrrfsub.onetake.project;

import net.minecraft.world.phys.Vec3;

/**
 * Something that happens in the world while a shot is filmed. Only this client sees it, and nothing breaks.
 *
 * @param at when it happens, in seconds after the start of the shot
 * @param color as RGB, or null for one that fits
 */
public record Burst(double at, Kind kind, Vec3 position, Integer color) {
	public enum Kind {
		FIREWORK, LIGHTNING, EXPLOSION, MAGIC, HEARTS, SMOKE
	}
}
