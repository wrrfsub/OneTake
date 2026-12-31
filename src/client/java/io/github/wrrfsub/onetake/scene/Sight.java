package io.github.wrrfsub.onetake.scene;

import java.util.Locale;

import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import io.github.wrrfsub.onetake.camera.CameraPose;

/** Tells what is in the middle of a picture, so the AI knows where the things it sees are. */
public final class Sight {
	private static final double RANGE = 256;

	private Sight() {
	}

	public static String describe(Level level, CameraPose pose) {
		Vec3 from = pose.position();
		Vec3 to = from.add(pose.direction().scale(RANGE));
		BlockHitResult hit = level.clip(new ClipContext(
				from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, CollisionContext.empty()));

		if (hit.getType() == HitResult.Type.MISS) {
			return "nothing but sky or far land in the middle";
		}

		return String.format(Locale.ROOT, "%s at %s in the middle, %.0f blocks away",
				PathInspector.name(level.getBlockState(hit.getBlockPos())),
				PathInspector.format(hit.getBlockPos()),
				hit.getLocation().distanceTo(from));
	}
}
