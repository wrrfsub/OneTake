package io.github.wrrfsub.onetake.scene;

import net.minecraft.world.phys.AABB;

/** Something nearby that could be worth filming. */
public record Spot(String description, AABB box) {
	double size() {
		return Math.max(box.getYsize(), Math.hypot(box.getXsize(), box.getZsize()));
	}
}
