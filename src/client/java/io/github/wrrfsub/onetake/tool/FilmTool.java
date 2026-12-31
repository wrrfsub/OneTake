package io.github.wrrfsub.onetake.tool;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

import io.github.wrrfsub.onetake.camera.CameraPath;
import io.github.wrrfsub.onetake.camera.CameraPose;
import io.github.wrrfsub.onetake.camera.Easing;
import io.github.wrrfsub.onetake.camera.Keyframe;
import io.github.wrrfsub.onetake.mcp.ToolException;
import io.github.wrrfsub.onetake.mcp.ToolResult;
import io.github.wrrfsub.onetake.scene.PathInspector;
import io.github.wrrfsub.onetake.studio.Frame;
import io.github.wrrfsub.onetake.studio.Shoot;
import io.github.wrrfsub.onetake.studio.Studio;
import io.github.wrrfsub.onetake.video.ContactSheet;
import io.github.wrrfsub.onetake.video.Ffmpeg;
import io.github.wrrfsub.onetake.video.Library;
import io.github.wrrfsub.onetake.video.Take;
import io.github.wrrfsub.onetake.video.TakeReview;
import io.github.wrrfsub.onetake.video.VideoWriter;

final class FilmTool extends RecordTool<FilmTool.Input> {
	private static final int MAX_KEYFRAMES = 20;
	private static final int PICTURES = 6;
	private static final int WARM_UP_FRAMES = 60;
	private static final double NOTICEABLE_SLOWDOWN = 1.3;

	record Input(String name, List<View> keyframes, Double seconds, String easing, Double time, Double timeEnd,
			Boolean clearWeather, Boolean showPlayer, Double width, Double height, Double fps, Boolean force) {
	}

	private final Library library;
	private final Jobs jobs;

	FilmTool(Library library, Jobs jobs) {
		super("film", Input.class);
		this.library = library;
		this.jobs = jobs;
	}

	@Override
	ToolResult call(Input input) throws Exception {
		String name = Arguments.fileName("name", input.name());
		VideoSize size = VideoSize.of(input.width(), input.height(), input.fps(), VideoSize.FULL_HD);
		int count = (int) Math.round(Arguments.number("seconds", input.seconds(), 0.5, 60) * size.fps());
		List<CameraPose> poses = poses(input, count);

		if (!Arguments.flag(input.force(), false)) {
			refuseProblems(poses, size.fps());
		}

		List<Frame> frames = frames(poses, input);
		boolean showPlayer = Arguments.flag(input.showPlayer(), false);
		boolean clearWeather = Arguments.flag(input.clearWeather(), true);
		Take take = new Take(name, size.width(), size.height(), size.fps(), count);

		return jobs.run(FilmTool::progress, () -> film(take, showPlayer, clearWeather, frames));
	}

	private static List<CameraPose> poses(Input input, int count) {
		List<Keyframe> keyframes = new ArrayList<>();

		for (View view : Arguments.list("keyframes", input.keyframes(), MAX_KEYFRAMES)) {
			keyframes.add(view.toKeyframe("Keyframe " + (keyframes.size() + 1)));
		}

		CameraPath path = new CameraPath(keyframes, Arguments.choice("easing", input.easing(), Easing.class, Easing.NONE));
		List<CameraPose> poses = new ArrayList<>(count);

		for (int i = 0; i < count; i++) {
			poses.add(path.poseAt((double) i / (count - 1)));
		}

		return poses;
	}

	private static void refuseProblems(List<CameraPose> poses, int fps) throws Exception {
		List<String> problems = Game.callWithCamera(() -> new PathInspector(Minecraft.getInstance().level).inspect(poses, fps));

		if (!problems.isEmpty()) {
			throw new ToolException("Nothing was filmed, because of this:\n- " + String.join("\n- ", problems)
					+ "\nChange the keyframes, or use force if it's meant to be like this.");
		}
	}

	private static List<Frame> frames(List<CameraPose> poses, Input input) {
		OptionalDouble start = Arguments.timeOfDay("time", input.time());
		OptionalDouble end = Arguments.timeOfDay("time_end", input.timeEnd());

		if (end.isPresent() && start.isEmpty()) {
			throw new ToolException("time_end needs time as well.");
		}

		List<Frame> frames = new ArrayList<>(Collections.nCopies(WARM_UP_FRAMES, new Frame(poses.getFirst(), start, false)));

		for (int i = 0; i < poses.size(); i++) {
			double progress = (double) i / (poses.size() - 1);
			OptionalDouble time = end.isEmpty() ? start : OptionalDouble.of(Mth.lerp(progress, start.getAsDouble(), end.getAsDouble()));
			frames.add(new Frame(poses.get(i), time, true));
		}

		return frames;
	}

	private ToolResult film(Take take, boolean showPlayer, boolean clearWeather, List<Frame> frames) throws Exception {
		Ffmpeg ffmpeg = Ffmpeg.find(library.programs());
		TakeReview review = new TakeReview(take.width(), take.height(), take.fps(), take.frames(), PICTURES);
		Studio.Report report;

		try (VideoWriter writer = new VideoWriter(
				ffmpeg, library.takeFile(take.name()), library.log(), take.width(), take.height(), take.fps(), review)) {
			report = Game.film(new Shoot(take.width(), take.height(), take.fps(), showPlayer, clearWeather, frames, writer));
			writer.finish();
		}

		library.save(take);
		return ToolResult.text(describe(take, review, report)).withJpeg(ContactSheet.jpeg(review.pictures()));
	}

	private static String describe(Take take, TakeReview review, Studio.Report report) throws Exception {
		List<String> problems = new ArrayList<>(review.problems());

		if (report.terrainMissing()) {
			problems.add("Some of the world didn't load in time, so parts may be missing in the picture.");
		}

		if (report.slowdown() > NOTICEABLE_SLOWDOWN && !Game.call(() -> Minecraft.getInstance().hasSingleplayerServer())) {
			problems.add(String.format(Locale.ROOT,
					"This computer needed %.1f times as long as the shot, but the server didn't wait. Players and mobs move that much too fast.",
					report.slowdown()));
		}

		return String.format(Locale.ROOT, "Filmed %s: %.1f s, %dx%d at %d fps. ", take.name(), take.seconds(), take.width(), take.height(), take.fps())
				+ (problems.isEmpty() ? "No jumps or dark parts found." : "Problems:\n- " + String.join("\n- ", problems))
				+ "\nThe pictures go from the start to the end, " + ContactSheet.columns(review.pictures().size()) + " in a row.";
	}

	private static String progress() {
		Studio.Progress progress = Studio.get().progress();
		return "filmed " + progress.filmed() + " of " + progress.total() + " frames";
	}
}
