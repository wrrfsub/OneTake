package io.github.wrrfsub.onetake.tool;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.google.gson.JsonElement;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import io.github.wrrfsub.onetake.acting.Moment;
import io.github.wrrfsub.onetake.acting.Performance;
import io.github.wrrfsub.onetake.acting.Recorder;
import io.github.wrrfsub.onetake.acting.Walk;
import io.github.wrrfsub.onetake.mcp.ToolResult;
import io.github.wrrfsub.onetake.video.Library;

final class ActTool extends RecordTool<ActTool.Input> {
	private static final int MAX_PLACES = 40;
	private static final double LONGEST_STAY = 60;
	private static final double STEP_UP = 1.3;
	private static final double DEEPEST_FALL = 24;

	record Input(String name, List<List<Double>> path, String gait, Boolean fight, Double stay, String skin) {
	}

	private final Library library;

	ActTool(Library library) {
		super("act", Input.class);
		this.library = library;
	}

	@Override
	ToolResult call(Input input) throws Exception {
		String name = Arguments.fileName("name", input.name());
		List<Vec3> path = new ArrayList<>();

		for (List<Double> place : Arguments.list("path", input.path(), MAX_PLACES)) {
			path.add(Arguments.position("Place " + (path.size() + 1), place));
		}

		Walk.Gait gait = Arguments.choice("gait", input.gait(), Walk.Gait.class, Walk.Gait.WALK);
		double stay = Arguments.number("stay", input.stay(), 0, LONGEST_STAY, 1);
		Performance performance = Game.callWithCamera(() -> {
			Minecraft minecraft = Minecraft.getInstance();
			Map<EquipmentSlot, JsonElement> outfit = Recorder.outfitOf(minecraft.player);
			return Walk.along(path, gait, Arguments.flag(input.fight(), false), stay, place -> ground(minecraft.level, place), outfit,
					Arguments.text("skin", input.skin()));
		});
		library.save(name, performance);
		Moment end = performance.at(performance.seconds());
		return ToolResult.text(String.format(Locale.ROOT,
				"%s takes %.1f s and ends at [%.1f, %.1f, %.1f]. Use it in the cast of a shot, and check the pictures: they walk straight and don't avoid walls.",
				name, performance.seconds(), end.position().x, end.position().y, end.position().z));
	}

	private static Vec3 ground(Level level, Vec3 place) {
		BlockHitResult hit = level.clip(new ClipContext(place.add(0, STEP_UP, 0), place.add(0, -DEEPEST_FALL, 0),
				ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
		return hit.getType() == HitResult.Type.MISS || hit.isInside() ? place : new Vec3(place.x, hit.getLocation().y, place.z);
	}
}
