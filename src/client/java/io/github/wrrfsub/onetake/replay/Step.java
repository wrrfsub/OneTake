package io.github.wrrfsub.onetake.replay;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Where somebody other than the recording player was in a tick. */
record Step(int tick, double x, double y, double z) {
	static final int TICKS_APART = 4;

	Vec3 position() {
		return new Vec3(x, y, z);
	}

	/** Fills in the ticks between the steps. The result starts with the tick of the first one. */
	static List<Vec3> everyTick(List<Step> steps) {
		List<Vec3> positions = new ArrayList<>(List.of(steps.getFirst().position()));

		for (int i = 1; i < steps.size(); i++) {
			Step from = steps.get(i - 1);
			Step to = steps.get(i);

			for (int tick = from.tick() + 1; tick <= to.tick(); tick++) {
				positions.add(from.position().lerp(to.position(), Mth.inverseLerp(tick, from.tick(), to.tick())));
			}
		}

		return positions;
	}
}
