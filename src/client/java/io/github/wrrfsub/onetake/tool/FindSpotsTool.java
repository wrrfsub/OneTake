package io.github.wrrfsub.onetake.tool;

import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;
import java.util.StringJoiner;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

import io.github.wrrfsub.onetake.camera.Keyframe;
import io.github.wrrfsub.onetake.mcp.ToolException;
import io.github.wrrfsub.onetake.mcp.ToolResult;
import io.github.wrrfsub.onetake.project.Weather;
import io.github.wrrfsub.onetake.scene.Spot;
import io.github.wrrfsub.onetake.scene.SpotFinder;
import io.github.wrrfsub.onetake.scene.ViewFinder;
import io.github.wrrfsub.onetake.video.ContactSheet;

final class FindSpotsTool extends RecordTool<FindSpotsTool.Input> {
	private static final int CANDIDATES = 20;
	private static final int MAX_SPOTS = 9;
	private static final int WARM_UP_FRAMES = 20;

	record Input(Double radius, Double time) {
	}

	private record View(Spot spot, Keyframe keyframe) {
	}

	private final Jobs jobs;

	FindSpotsTool(Jobs jobs) {
		super("find_spots", Input.class);
		this.jobs = jobs;
	}

	@Override
	ToolResult call(Input input) throws Exception {
		int radius = (int) Arguments.number("radius", input.radius(), 1, 16, 8);
		OptionalDouble time = Arguments.optional(Arguments.timeOfDay("time", input.time()));
		return jobs.run(() -> "looking for places to film", () -> find(radius, time));
	}

	private static ToolResult find(int radius, OptionalDouble time) throws Exception {
		List<View> views = Game.callWithCamera(() -> views(Minecraft.getInstance(), radius));

		if (views.isEmpty()) {
			throw new ToolException("Nothing stands out here. Look at the map in scene_info for coasts and valleys, or go somewhere else.");
		}

		Snapshots snapshots = Snapshots.take(views.stream().map(view -> view.keyframe().pose()).toList(), List.of(), time, false, Weather.CLEAR, WARM_UP_FRAMES);
		return ToolResult.text(describe(views)).withJpeg(ContactSheet.jpeg(snapshots.pictures()));
	}

	private static List<View> views(Minecraft minecraft, int radius) {
		ViewFinder finder = new ViewFinder(minecraft.level);
		return new SpotFinder(minecraft.level, minecraft.player.blockPosition(), radius).find(CANDIDATES).stream()
				.flatMap(spot -> finder.find(spot).map(keyframe -> new View(spot, keyframe)).stream())
				.limit(MAX_SPOTS)
				.toList();
	}

	private static String describe(List<View> views) {
		StringJoiner lines = new StringJoiner("\n");
		lines.add("Pictures from left to right, " + ContactSheet.columns(views.size()) + " in a row. Try other angles with look before filming.");

		for (int i = 0; i < views.size(); i++) {
			Keyframe keyframe = views.get(i).keyframe();
			lines.add((i + 1) + ". " + views.get(i).spot().description()
					+ ". Camera at " + format(keyframe.position()) + ", target " + format(keyframe.target()));
		}

		return lines.toString();
	}

	private static String format(Vec3 position) {
		return String.format(Locale.ROOT, "[%.1f, %.1f, %.1f]", position.x, position.y, position.z);
	}
}
