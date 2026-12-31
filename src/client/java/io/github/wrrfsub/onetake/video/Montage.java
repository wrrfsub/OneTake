package io.github.wrrfsub.onetake.video;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.IntConsumer;

import javax.imageio.ImageIO;

import io.github.wrrfsub.onetake.project.Fade;

/**
 * Cuts clips and music to a finished video. The clips are encoded one after the other and joined at the end, because
 * decoding all of them at once takes more memory than many computers have left next to Minecraft.
 */
public final class Montage {
	private static final int PREVIEW_WIDTH = 400;

	/** @param start where in the file the music starts, in seconds */
	public record Soundtrack(Path file, double start, double fadeOut) {
	}

	private final Ffmpeg ffmpeg;
	private final int width;
	private final int height;
	private final int fps;

	public Montage(Ffmpeg ffmpeg, int width, int height, int fps) {
		this.ffmpeg = ffmpeg;
		this.width = width;
		this.height = height;
		this.fps = fps;
	}

	/**
	 * @param cut told the number of clips that are done
	 * @return the length of the video in seconds
	 */
	public double make(List<Clip> clips, Optional<Soundtrack> music, Path output, IntConsumer cut)
			throws IOException, InterruptedException {
		Path workspace = Files.createTempDirectory(output.getParent(), ".cutting");

		try {
			List<String> parts = new ArrayList<>();
			double end = 0;
			int frames = 0;

			for (int i = 0; i < clips.size(); i++) {
				String part = i + ".mp4";
				Clip clip = clips.get(i);
				end += clip.length();
				int clipFrames = (int) Math.round(end * fps) - frames;
				frames += clipFrames;
				Optional<Path> card = Optional.empty();

				if (clip.card().isPresent()) {
					card = Optional.of(workspace.resolve(i + ".png"));
					ImageIO.write(clip.card().get(), "png", card.get().toFile());
				}

				ffmpeg.run(cutArguments(clip, card, clipFrames, workspace.resolve(part)));
				parts.add("file '" + part + "'");
				cut.accept(i + 1);
			}

			Path list = Files.write(workspace.resolve("parts.txt"), parts);
			Path joined = workspace.resolve("joined.mp4");
			double seconds = (double) frames / fps;
			ffmpeg.run(joinArguments(list, music, seconds, joined));
			Files.move(joined, output);
			return seconds;
		} finally {
			delete(workspace);
		}
	}

	/** Small pictures from the whole video in one JPEG, one every few seconds. */
	public byte[] preview(Path video, double step, int columns, int rows) throws IOException, InterruptedException {
		String filter = String.format(Locale.ROOT, "fps=%.6f:start_time=0:round=up,scale=%d:-2,tile=%dx%d:padding=4",
				1 / step, PREVIEW_WIDTH, columns, rows);
		return ffmpeg.read(List.of("-i", video.toString(), "-vf", filter, "-frames:v", "1", "-q:v", "4", "-f", "mjpeg", "-"));
	}

	private List<String> cutArguments(Clip clip, Optional<Path> card, int frames, Path output) {
		List<String> arguments = new ArrayList<>(List.of("-i", clip.take().toString()));
		card.ifPresent(picture -> arguments.addAll(List.of("-loop", "1", "-framerate", String.valueOf(fps), "-i", picture.toString())));
		arguments.addAll(List.of("-filter_complex", filter(clip, (double) frames / fps), "-map", "[out]", "-frames:v", String.valueOf(frames)));
		arguments.addAll(ffmpeg.finishedOptions());
		arguments.addAll(Color.TAGS);
		arguments.addAll(List.of("-video_track_timescale", String.valueOf(fps * 1000), output.toString()));
		return arguments;
	}

	private String filter(Clip clip, double length) {
		StringBuilder filter = new StringBuilder(String.format(Locale.ROOT,
				"[0:v]fps=%d,scale=%d:%d:force_original_aspect_ratio=increase:flags=lanczos,crop=%d:%d,setsar=1",
				fps, width, height, width, height));

		if (clip.card().isPresent()) {
			filter.append(String.format(Locale.ROOT,
					"[video];[1:v]format=rgba,fade=in:st=%s:d=%s:alpha=1,fade=out:st=%s:d=%s:alpha=1[card];[video][card]overlay",
					number(Card.DELAY), number(Card.FADE), number(Math.max(0, length - Card.FADE)), number(Card.FADE)));
		}

		filter.append(fade("in", clip.fadeIn(), 0)).append(fade("out", clip.fadeOut(), length - clip.fadeOut().seconds()));
		return filter.append(",format=yuv420p[out]").toString();
	}

	private static String fade(String direction, Fade fade, double start) {
		return fade.seconds() <= 0 ? ""
				: String.format(Locale.ROOT, ",fade=%s:st=%s:d=%s:color=0x%06X", direction, number(start), number(fade.seconds()), fade.color());
	}

	private static List<String> joinArguments(Path list, Optional<Soundtrack> music, double seconds, Path output) {
		List<String> arguments = new ArrayList<>(List.of("-f", "concat", "-safe", "0", "-i", list.toString()));

		music.ifPresent(track -> {
			String fade = track.fadeOut() > 0
					? ",afade=out:st=" + number(seconds - track.fadeOut()) + ":d=" + number(track.fadeOut())
					: "";
			arguments.addAll(List.of(
					"-ss", number(track.start()), "-i", track.file().toString(),
					"-map", "0:v", "-map", "1:a", "-af", "apad" + fade, "-c:a", "aac", "-b:a", "256k", "-t", number(seconds)));
		});

		arguments.addAll(List.of("-c:v", "copy", "-movflags", "+faststart", output.toString()));
		return arguments;
	}

	private static String number(double value) {
		return String.format(Locale.ROOT, "%.4f", value);
	}

	private static void delete(Path folder) throws IOException {
		try (var files = Files.list(folder)) {
			for (Path file : files.toList()) {
				Files.delete(file);
			}
		}

		Files.delete(folder);
	}
}
