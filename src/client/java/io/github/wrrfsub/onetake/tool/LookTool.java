package io.github.wrrfsub.onetake.tool;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.StringJoiner;

import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;

import io.github.wrrfsub.onetake.camera.CameraPose;
import io.github.wrrfsub.onetake.mcp.ToolResult;
import io.github.wrrfsub.onetake.scene.PathInspector;
import io.github.wrrfsub.onetake.scene.Sight;
import io.github.wrrfsub.onetake.video.ContactSheet;

final class LookTool extends RecordTool<LookTool.Input> {
	private static final int MAX_VIEWS = 9;
	private static final int WARM_UP_FRAMES = 20;

	record Input(List<View> views, Double time, Boolean clearWeather, Boolean showPlayer) {
	}

	private final Jobs jobs;

	LookTool(Jobs jobs) {
		super("look", Input.class);
		this.jobs = jobs;
	}

	@Override
	ToolResult call(Input input) throws Exception {
		List<View> views = Arguments.list("views", input.views(), MAX_VIEWS);
		List<CameraPose> poses = new ArrayList<>();

		for (View view : views) {
			poses.add(view.toKeyframe("View " + (poses.size() + 1)).pose());
		}

		OptionalDouble time = Arguments.optional(Arguments.timeOfDay("time", input.time()));
		boolean showPlayer = Arguments.flag(input.showPlayer(), false);
		boolean clearWeather = Arguments.flag(input.clearWeather(), true);

		return jobs.run(() -> "taking pictures", () -> {
			Snapshots snapshots = Snapshots.take(poses, time, showPlayer, clearWeather, WARM_UP_FRAMES);
			return ToolResult.text(describe(poses) + (snapshots.terrainMissing() ? "\nSome of the world didn't load in time and may be missing." : ""))
					.withJpeg(ContactSheet.jpeg(snapshots.pictures()));
		});
	}

	private static String describe(List<CameraPose> poses) throws Exception {
		return Game.callWithCamera(() -> {
			Level level = Minecraft.getInstance().level;
			PathInspector inspector = new PathInspector(level);
			StringJoiner lines = new StringJoiner("\n");
			lines.add("Pictures from left to right, " + ContactSheet.columns(poses.size()) + " in a row:");

			for (int i = 0; i < poses.size(); i++) {
				String obstacle = inspector.obstacle(poses.get(i).position());
				lines.add((i + 1) + ". " + Sight.describe(level, poses.get(i))
						+ (obstacle == null ? "" : ". Problem: the camera " + obstacle));
			}

			return lines.toString();
		});
	}
}
