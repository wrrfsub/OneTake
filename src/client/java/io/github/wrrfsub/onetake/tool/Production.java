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
import java.util.stream.IntStream;

import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import io.github.wrrfsub.onetake.acting.Track;
import io.github.wrrfsub.onetake.camera.CameraPose;
import io.github.wrrfsub.onetake.mcp.ToolException;
import io.github.wrrfsub.onetake.mcp.ToolResult;
import io.github.wrrfsub.onetake.project.Burst;
import io.github.wrrfsub.onetake.project.Effects;
import io.github.wrrfsub.onetake.project.Look;
import io.github.wrrfsub.onetake.project.Pace;
import io.github.wrrfsub.onetake.project.Project;
import io.github.wrrfsub.onetake.project.Role;
import io.github.wrrfsub.onetake.project.Shot;
import io.github.wrrfsub.onetake.project.ShotCamera;
import io.github.wrrfsub.onetake.project.Transition;
import io.github.wrrfsub.onetake.project.VideoSize;
import io.github.wrrfsub.onetake.replay.ReplayWorld;
import io.github.wrrfsub.onetake.scene.PathInspector;
import io.github.wrrfsub.onetake.studio.Frame;
import io.github.wrrfsub.onetake.studio.FrameSink;
import io.github.wrrfsub.onetake.studio.Shoot;
import io.github.wrrfsub.onetake.studio.Studio;
import io.github.wrrfsub.onetake.video.Card;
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
	private static final int BLUR_EXPOSURES = 4;
	private static final double DRAFT_PIXELS = 640;
	private static final int DRAFT_FPS = 20;
	private static final double WALL_DISTANCE = 0.35;
	private static final double BODY = 0.6;
	private static final double SHUTTER_SECONDS = 1.0 / 60;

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
	public ShotCamera camera(Shot shot) {
		Effects effects = shot.effects();

		if (effects.follow() == null) {
			return new ShotCamera(shot);
		}

		String who = effects.follow().who();
		Optional<Track> inReplay = ReplayWorld.current().flatMap(replay -> replay.replay().track(who));

		if (inReplay.isPresent()) {
			return new ShotCamera(shot, inReplay.get(), effects.moment() == null ? 0 : effects.moment(), Production::freePart);
		}

		double start = effects.roles().stream().filter(role -> role.performance().equals(who)).mapToDouble(Role::start).findFirst().orElse(0);
		return new ShotCamera(shot, library.performance(who).stream().findFirst().map(Track::new).orElse(null), start, Production::freePart);
	}

	/** @return how much of the way between two points a camera can go before it's in a block, from 0 to 1 */
	private static double freePart(Vec3 from, Vec3 to) {
		HitResult hit = Minecraft.getInstance().level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
		double length = from.distanceTo(to);
		return hit.getType() == HitResult.Type.MISS || length == 0 ? 1 : Math.max(0, hit.getLocation().distanceTo(from) - WALL_DISTANCE) / length;
	}

	/** Has to be called on the render thread. */
	public List<String> pathProblems(Shot shot, int fps) {
		ShotCamera camera = camera(shot);
		List<CameraPose> poses = IntStream.range(0, frameCount(shot, fps)).mapToObj(i -> camera.poseAt((double) i / fps)).toList();
		List<String> problems = new PathInspector(Minecraft.getInstance().level).inspect(poses, fps);

		if (camera.closest() < BODY) {
			problems.add("The camera goes through " + shot.effects().follow().who() + ". Add a keyframe that leads it around them.");
		}

		return problems;
	}

	Filmed film(Shot shot, VideoSize size) throws Exception {
		step = "filming " + shot.name();
		int exposures = size.motionBlur() ? BLUR_EXPOSURES : 1;
		Take take = new Take(shot, size, frameCount(shot, size.fps()));
		TakeReview review = review(take);
		Studio.Report report;

		try (VideoWriter writer = new VideoWriter(Ffmpeg.find(library.programs()), library.takeFile(shot.name()), library.log(),
				size.width(), size.height(), size.fps(), exposures, review)) {
			report = Game.film(shoot(shot, size, exposures, writer));
			writer.finish();
		}

		library.save(take);
		return new Filmed(take, problems(review, report), pictures(shot, review));
	}

	/** Films a shot small and with few frames, only to see what is in it. */
	Filmed draft(Shot shot, VideoSize size) throws Exception {
		step = "trying " + shot.name();
		double scale = DRAFT_PIXELS / Math.max(size.width(), size.height());
		VideoSize small = new VideoSize((int) (size.width() * scale / 2) * 2, (int) (size.height() * scale / 2) * 2, DRAFT_FPS, false);
		Take take = new Take(shot, small, frameCount(shot, DRAFT_FPS));
		TakeReview review = review(take);
		Studio.Report report = Game.film(shoot(shot, small, 1, image -> {
			try (image) {
				review.add(image.getPixelBytes());
			}
		}));
		return new Filmed(take, problems(review, report), pictures(shot, review));
	}

	private static TakeReview review(Take take) {
		return new TakeReview(take.size().width(), take.size().height(), take.size().fps(), take.frames(), PICTURES,
				take.shot().effects().bursts().stream().map(Burst::at).toList());
	}

	private Shoot shoot(Shot shot, VideoSize size, int exposures, FrameSink sink) throws Exception {
		ShotCamera camera = Game.call(() -> camera(shot));
		return new Shoot(size.width(), size.height(), size.fps() * exposures, shot.showPlayer(), shot.weather(),
				library.cast(shot), shot.effects().bursts(), shot.effects().moment(), frames(shot, camera, size.fps(), exposures), sink);
	}

	/** The pictures of a take as they will be in the video, with their look and titles. */
	private List<BufferedImage> pictures(Shot shot, TakeReview review) throws Exception {
		List<BufferedImage> pictures = review.pictures();
		Look look = shot.effects().look();

		for (int i = 0; i < pictures.size(); i++) {
			BufferedImage picture = pictures.get(i);
			double second = shot.seconds() * i / Math.max(1, pictures.size() - 1);

			for (int y = 0; look != Look.NONE && y < picture.getHeight(); y++) {
				for (int x = 0; x < picture.getWidth(); x++) {
					picture.setRGB(x, y, look.apply(picture.getRGB(x, y)));
				}
			}

			if (shot.effects().text().opacityAt(second, shot.seconds()) > 0.5) {
				Optional<BufferedImage> card = card(shot, picture.getWidth(), picture.getHeight());
				card.ifPresent(drawn -> picture.createGraphics().drawImage(drawn, 0, 0, null));
			}
		}

		return pictures;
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
			clips.add(new Clip(library.takeFile(shot.name()), shot.seconds(), project.fadeInOf(i), project.fadeOutOf(i),
					card(shot, project.size().width(), project.size().height()),
					shot.effects().text(), shot.effects().look(), shot.effects().sound(),
					i == 0 ? Transition.CUT : shot.effects().transition(), i == shots.size() - 1 ? Transition.CUT : shots.get(i + 1).effects().transition()));
		}

		Optional<Montage.Soundtrack> music = project.music() == null ? Optional.empty() : Optional.of(new Montage.Soundtrack(
				media(project.music()), project.musicStart(), clips.getLast().fadeOut().seconds(), project.musicVolume()));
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

	/** The logo and the titles of a shot. This reads files and can take a moment. */
	public Optional<BufferedImage> card(Shot shot, int width, int height) throws IOException, InterruptedException {
		if (shot.picture() == null && shot.effects().text().isEmpty()) {
			return Optional.empty();
		}

		Optional<BufferedImage> logo = shot.picture() == null ? Optional.empty()
				: Optional.of(Ffmpeg.find(library.programs()).picture(media(shot.picture())));
		return Optional.of(Card.draw(logo, shot.effects().text(), width, height));
	}

	/** One frame more than the shot is long, because cuts between frames can need it. */
	private static int frameCount(Shot shot, int fps) {
		return (int) Math.ceil(shot.seconds() * fps) + 1;
	}

	/** @param exposures how many pictures are taken for each frame, one shortly after the other */
	private static List<Frame> frames(Shot shot, ShotCamera camera, int fps, int exposures) {
		Pace pace = shot.effects().pace();
		double seconds = shot.seconds();
		double gap = Math.min(SHUTTER_SECONDS, 1.0 / fps) / exposures;
		Frame warmUp = new Frame(camera.poseAt(0), shot.timeOfDayAt(0), 0, 0, 1.0 / fps, false);
		List<Frame> frames = new ArrayList<>(Collections.nCopies(WARM_UP_FRAMES, warmUp));

		for (int i = 0; i < frameCount(shot, fps) * exposures; i++) {
			int exposure = i % exposures;
			double second = (double) (i / exposures) / fps + exposure * gap;
			double step = exposure > 0 ? gap : 1.0 / fps - (exposures - 1) * gap;
			frames.add(new Frame(camera.poseAt(second), shot.timeOfDayAt(second), second, pace.worldSecond(second, seconds), step * pace.at(second, seconds), true));
		}

		return frames;
	}

	private static List<String> problems(TakeReview review, Studio.Report report) throws Exception {
		List<String> problems = new ArrayList<>(review.problems());

		if (report.terrainMissing()) {
			problems.add("Some of the world didn't load in time, so parts may be missing in the picture.");
		}

		if (report.slowdown() > NOTICEABLE_SLOWDOWN && Game.call(() -> !Minecraft.getInstance().hasSingleplayerServer() && ReplayWorld.current().isEmpty())) {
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
