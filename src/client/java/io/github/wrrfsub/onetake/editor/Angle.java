package io.github.wrrfsub.onetake.editor;

import java.util.Locale;

import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/** Sides from which the camera can follow somebody. Offsets are told as if they were looking south. */
enum Angle {
	BEHIND(new Vec3(0, 2.4, -4.5)),
	FRONT(new Vec3(0, 1.7, 3.4)),
	SIDE(new Vec3(-3.4, 1.4, 0.6)),
	FEET(new Vec3(-1.3, 0.4, -1.9)),
	ABOVE(new Vec3(0, 11, -6));

	static final double SECONDS = 5;

	private final Vec3 offset;

	Angle(Vec3 offset) {
		this.offset = offset;
	}

	Vec3 offset() {
		return offset;
	}

	Vec3 target() {
		return this == FEET ? new Vec3(0, 0.7, 1.5) : new Vec3(0, 1.4, 0);
	}

	Component label() {
		return Component.translatable("onetake.editor.angle." + name().toLowerCase(Locale.ROOT));
	}
}
