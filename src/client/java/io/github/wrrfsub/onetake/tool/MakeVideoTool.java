package io.github.wrrfsub.onetake.tool;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.wrrfsub.onetake.mcp.ToolException;
import io.github.wrrfsub.onetake.mcp.ToolResult;
import io.github.wrrfsub.onetake.video.Clip;
import io.github.wrrfsub.onetake.video.Ffmpeg;
import io.github.wrrfsub.onetake.video.Library;
import io.github.wrrfsub.onetake.video.Montage;
import io.github.wrrfsub.onetake.video.Take;

final class MakeVideoTool extends RecordTool<MakeVideoTool.Input> {
	private static final int MAX_CLIPS = 60;
	private static final int PICTURES_PER_ROW = 4;
	private static final int PICTURE_ROWS = 4;
	private static final double SHORTEST_CLIP = 0.1;
	private static final double LONGEST_FADE = 10;

	record ClipInput(String take, Double start, Double seconds, String picture) {
	}

	record Input(String name, List<ClipInput> clips, String music, Double musicStart, Double fadeIn, Double fadeOut,
			Double width, Double height, Double fps) {
	}

	private final Library library;
	private final Jobs jobs;

	MakeVideoTool(Library library, Jobs jobs) {
		super("make_video", Input.class);
		this.library = library;
		this.jobs = jobs;
	}

	@Override
	ToolResult call(Input input) throws Exception {
		Path output = library.videoFile(Arguments.fileName("name", input.name()));

		if (Files.exists(output)) {
			throw new ToolException("There already is a video called " + input.name() + ". Use another name.");
		}

		List<Clip> clips = clips(input);
		Take first = clips.getFirst().take();
		VideoSize size = VideoSize.of(input.width(), input.height(), input.fps(), new VideoSize(first.width(), first.height(), first.fps()));
		Optional<Montage.Music> music = input.music() == null ? Optional.empty() : Optional.of(new Montage.Music(
				media(input.music()),
				Arguments.number("music_start", input.musicStart(), 0, 36_000, 0),
				clips.getLast().fadeOut()));

		AtomicInteger done = new AtomicInteger();
		return jobs.run(() -> "cut " + done + " of " + clips.size() + " clips", () -> make(clips, size, music, output, done));
	}

	private List<Clip> clips(Input input) throws IOException {
		List<ClipInput> inputs = Arguments.list("clips", input.clips(), MAX_CLIPS);
		List<Clip> clips = new ArrayList<>();

		for (int i = 0; i < inputs.size(); i++) {
			double fadeIn = i == 0 ? Arguments.number("fade_in", input.fadeIn(), 0, LONGEST_FADE, 0) : 0;
			double fadeOut = i == inputs.size() - 1 ? Arguments.number("fade_out", input.fadeOut(), 0, LONGEST_FADE, 1) : 0;
			clips.add(clip("Clip " + (i + 1), inputs.get(i), fadeIn, fadeOut));
		}

		return clips;
	}

	private Clip clip(String name, ClipInput input, double fadeIn, double fadeOut) throws IOException {
		Take take = library.take(Arguments.fileName(name + " take", input.take()))
				.orElseThrow(() -> new ToolException(name + ": there is no take called " + input.take() + "."));
		double start = Arguments.number(name + " start", input.start(), 0, take.seconds() - SHORTEST_CLIP, 0);
		double seconds = Arguments.number(name + " seconds", input.seconds(), SHORTEST_CLIP, take.seconds() - start, take.seconds() - start);
		Optional<Path> picture = input.picture() == null ? Optional.empty() : Optional.of(media(input.picture()));

		if (fadeIn + fadeOut > seconds) {
			throw new ToolException(name + " is shorter than its fades. Use shorter fades.");
		}

		return new Clip(take, start, seconds, fadeIn, fadeOut, picture);
	}

	private Path media(String name) throws IOException {
		return library.mediaFile(name).orElseThrow(() -> new ToolException("There is no file called " + name + " in " + library.media() + "."));
	}

	private ToolResult make(List<Clip> clips, VideoSize size, Optional<Montage.Music> music, Path output, AtomicInteger done) throws Exception {
		Montage montage = new Montage(Ffmpeg.find(library.programs()), size.width(), size.height(), size.fps());
		double seconds = montage.make(clips, library, music, output, done::set);
		double step = seconds / (PICTURES_PER_ROW * PICTURE_ROWS);

		return ToolResult.text(String.format(Locale.ROOT,
				"Finished: %s, %.1f s, %dx%d at %d fps.\nThe pictures are %.2f s apart, %d in a row. Look for shots that don't fit, then tell the player where the video is.",
				output, seconds, size.width(), size.height(), size.fps(), step, PICTURES_PER_ROW))
				.withJpeg(montage.preview(output, step, PICTURES_PER_ROW, PICTURE_ROWS));
	}
}
