package io.github.wrrfsub.onetake.tool;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.StringJoiner;

import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;

import io.github.wrrfsub.onetake.acting.Track;
import io.github.wrrfsub.onetake.camera.CameraPose;
import io.github.wrrfsub.onetake.mcp.ToolResult;
import io.github.wrrfsub.onetake.project.Weather;
import io.github.wrrfsub.onetake.replay.ReplayWorld;
import io.github.wrrfsub.onetake.scene.PathInspector;
import io.github.wrrfsub.onetake.scene.Sight;
import io.github.wrrfsub.onetake.video.ContactSheet;

final class LookTool extends RecordTool<LookTool.Input> {
	private static final int MAX_VIEWS = 9;
	private static final int WARM_UP_FRAMES = 20;

	record Input(List<View> views, Double time, String weather, Boolean showPlayer, Followed follow) {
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

		if (input.follow() == null) {
			for (View view : views) {
				poses.add(view.toKeyframe("View " + (poses.size() + 1)).pose());
			}
		}

		OptionalDouble time = Arguments.optional(Arguments.timeOfDay("time", input.time()));
		boolean showPlayer = Arguments.flag(input.showPlayer(), false);
		Weather weather = Arguments.choice("weather", input.weather(), Weather.class, Weather.CLEAR);

		List<Double> moments = moments(views);

		if (input.follow() != null) {
			Track track = Followed.inReplay(input.follow().follow().who());

			for (int i = 0; i < views.size(); i++) {
				poses.add(input.follow().place(views.get(i), "View " + (i + 1), track, moments.get(i)).pose());
			}
		}

		return jobs.run(() -> "taking pictures", () -> {
			Snapshots snapshots = Snapshots.take(poses, moments, time, showPlayer, weather, WARM_UP_FRAMES);
			return ToolResult.text(describe(poses) + (snapshots.terrainMissing() ? "\nSome of the world didn't load in time and may be missing." : ""))
					.withJpeg(ContactSheet.jpeg(snapshots.pictures()));
		});
	}

	/** @return where in the replay each picture is taken, or nothing outside of replays */
	private static List<Double> moments(List<View> views) throws Exception {
		Optional<Double> now = Game.call(() -> ReplayWorld.current().map(ReplayWorld::second));
		List<Double> moments = new ArrayList<>();

		for (int i = 0; now.isPresent() && i < views.size(); i++) {
			moments.add(Arguments.number("View " + (i + 1) + " at", views.get(i).at(), 0, Double.MAX_VALUE, now.get()));
		}

		return moments;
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
