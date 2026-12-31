package io.github.wrrfsub.onetake.tool;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.Future;

import net.minecraft.client.Minecraft;

import io.github.wrrfsub.onetake.camera.CameraPath;
import io.github.wrrfsub.onetake.camera.CameraPose;
import io.github.wrrfsub.onetake.mcp.ToolException;
import io.github.wrrfsub.onetake.mcp.ToolResult;
import io.github.wrrfsub.onetake.project.Project;
import io.github.wrrfsub.onetake.project.Shot;
import io.github.wrrfsub.onetake.project.VideoSize;
import io.github.wrrfsub.onetake.scene.PathInspector;
import io.github.wrrfsub.onetake.studio.Frame;
import io.github.wrrfsub.onetake.studio.Shoot;
import io.github.wrrfsub.onetake.studio.Studio;
import io.github.wrrfsub.onetake.video.Clip;
import io.github.wrrfsub.onetake.video.Ffmpeg;
import io.github.wrrfsub.onetake.video.Library;
import io.github.wrrfsub.onetake.video.Montage;
import io.github.wrrfsub.onetake.video.Take;
import io.github.wrrfsub.onetake.video.TakeReview;
import io.github.wrrfsub.onetake.video.VideoWriter;

/** Turns shots into takes, and projects into videos. */
public final class Production {
	private static final int PICTURES = 6;
	private static final int PICTURES_PER_ROW = 4;
	private static final int PICTURE_ROWS = 4;
	private static final int WARM_UP_FRAMES = 60;
	private static final double NOTICEABLE_SLOWDOWN = 1.3;

	record Filmed(Take take, List<String> problems, List<BufferedImage> pictures) {
	}

	record Video(Path file, double seconds, Montage montage) {
	}

	private final Library library;
	private volatile String step = "";

	public Production(Library library) {
		this.library = library;
	}

	/** What is happening right now, for people who wait for it. */
	public String progress() {
		Studio.Progress frames = Studio.get().progress();
		return Studio.get().isFilming() && frames.total() > 0 ? step + ", " + 100 * frames.filmed() / frames.total() + "%" : step;
	}

	public boolean isFilmed(Shot shot, VideoSize size) throws IOException {
		return library.take(shot.name()).filter(take -> take.shows(shot, size)).isPresent();
	}

	/** Has to be called on the render thread. */
	public static List<String> pathProblems(Shot shot, int fps) {
		return new PathInspector(Minecraft.getInstance().level).inspect(poses(shot, fps), fps);
	}

	Filmed film(Shot shot, VideoSize size) throws Exception {
		step = "filming " + shot.name();
		List<CameraPose> poses = poses(shot, size.fps());
		Take take = new Take(shot, size, poses.size());
		Ffmpeg ffmpeg = Ffmpeg.find(library.programs());
		TakeReview review = new TakeReview(size.width(), size.height(), size.fps(), take.frames(), PICTURES);
		Studio.Report report;

		try (VideoWriter writer = new VideoWriter(
				ffmpeg, library.takeFile(shot.name()), library.log(), size.width(), size.height(), size.fps(), review)) {
			report = Game.film(new Shoot(size.width(), size.height(), size.fps(), shot.showPlayer(), shot.clearWeather(),
					frames(shot, poses, size.fps()), writer));
			writer.finish();
		}

		library.save(take);
		return new Filmed(take, problems(review, report), review.pictures());
	}

	/** Films everything that isn't filmed yet or has changed, and cuts it. */
	Video make(Project project, String name) throws Exception {
		List<Shot> shots = project.shots();

		for (Shot shot : shots) {
			if (!isFilmed(shot, project.size())) {
				film(shot, project.size());
			}
		}

		List<Clip> clips = new ArrayList<>();

		for (int i = 0; i < shots.size(); i++) {
			Shot shot = shots.get(i);
			double half = shot.seconds() / 2;
			clips.add(new Clip(
					library.takeFile(shot.name()),
					shot.seconds(),
					i == 0 ? Math.min(half, project.fadeIn()) : 0,
					i == shots.size() - 1 ? Math.min(half, project.fadeOut()) : 0,
					shot.picture() == null ? Optional.empty() : Optional.of(media(shot.picture()))));
		}

		Optional<Montage.Soundtrack> music = project.music() == null ? Optional.empty() : Optional.of(new Montage.Soundtrack(
				media(project.music()), project.musicStart(), clips.getLast().fadeOut()));
		VideoSize size = project.size();
		Montage montage = new Montage(Ffmpeg.find(library.programs()), size.width(), size.height(), size.fps());
		Path output = library.videoFile(name);
		step = "cutting the video";
		double seconds = montage.make(clips, music, output, done -> step = "cut " + done + " of " + clips.size() + " shots");
		return new Video(output, seconds, montage);
	}

	/** Makes the video of a project, or throws a {@link ToolException} at once if that can't work. */
	public Future<ToolResult> start(Jobs jobs, Project project, String name) throws IOException {
		check(project, Arguments.fileName("name", name));
		return jobs.submit(this::progress, () -> describe(make(project, name), project.size()));
	}

	static ToolResult describe(Video video, VideoSize size) throws Exception {
		double step = video.seconds() / (PICTURES_PER_ROW * PICTURE_ROWS);
		return ToolResult.text(String.format(Locale.ROOT,
				"Finished: %s, %.1f s, %dx%d at %d fps.\nThe pictures are %.2f s apart, %d in a row. Look for shots that don't fit, then tell the player where the video is.",
				video.file(), video.seconds(), size.width(), size.height(), size.fps(), step, PICTURES_PER_ROW))
				.withJpeg(video.montage().preview(video.file(), step, PICTURES_PER_ROW, PICTURE_ROWS));
	}

	Path media(String name) throws IOException {
		return Arguments.media(library, name);
	}

	/** One frame more than the shot is long, because cuts between frames can need it. */
	private static List<CameraPose> poses(Shot shot, int fps) {
		CameraPath path = shot.path();
		List<CameraPose> poses = new ArrayList<>();

		for (int i = 0; i <= Math.ceil(shot.seconds() * fps); i++) {
			poses.add(path.poseAt(i / (fps * shot.seconds())));
		}

		return poses;
	}

	private static List<Frame> frames(Shot shot, List<CameraPose> poses, int fps) {
		List<Frame> frames = new ArrayList<>(Collections.nCopies(WARM_UP_FRAMES, new Frame(poses.getFirst(), shot.timeOfDayAt(0), false)));

		for (int i = 0; i < poses.size(); i++) {
			frames.add(new Frame(poses.get(i), shot.timeOfDayAt((double) i / fps), true));
		}

		return frames;
	}

	private static List<String> problems(TakeReview review, Studio.Report report) throws Exception {
		List<String> problems = new ArrayList<>(review.problems());

		if (report.terrainMissing()) {
			problems.add("Some of the world didn't load in time, so parts may be missing in the picture.");
		}

		if (report.slowdown() > NOTICEABLE_SLOWDOWN && !Game.call(() -> Minecraft.getInstance().hasSingleplayerServer())) {
			problems.add(String.format(Locale.ROOT,
					"This computer needed %.1f times as long as the shot, but the server didn't wait. Players and mobs move that much too fast.",
					report.slowdown()));
		}

		return problems;
	}

	/** @throws ToolException if the project can't become a video with this name */
	void check(Project project, String name) throws IOException {
		if (project.shots().isEmpty()) {
			throw new ToolException("There are no shots on the timeline yet.");
		}

		if (Files.exists(library.videoFile(name))) {
			throw new ToolException("There already is a video called " + name + ". Use another name.");
		}

		if (project.music() != null) {
			media(project.music());
		}

		for (Shot shot : project.shots()) {
			if (shot.picture() != null) {
				media(shot.picture());
			}
		}
	}
}
