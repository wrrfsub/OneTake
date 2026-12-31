package io.github.wrrfsub.onetake.video;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.IntConsumer;

/**
 * Cuts clips and music to a finished video. The clips are encoded one after the other and joined at the end, because
 * decoding all of them at once takes more memory than many computers have left next to Minecraft.
 */
public final class Montage {
	private static final double PICTURE_WIDTH = 0.42;
	private static final double PICTURE_DELAY = 0.4;
	private static final double PICTURE_FADE = 0.6;
	private static final int PREVIEW_WIDTH = 400;

	/** @param start where in the file the music starts, in seconds */
	public record Music(Path file, double start, double fadeOut) {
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
	public double make(List<Clip> clips, Library library, Optional<Music> music, Path output, IntConsumer cut)
			throws IOException, InterruptedException {
		Path workspace = Files.createTempDirectory(output.getParent(), ".cutting");

		try {
			List<String> parts = new ArrayList<>();

			for (int i = 0; i < clips.size(); i++) {
				String part = i + ".mp4";
				ffmpeg.run(cutArguments(clips.get(i), library.takeFile(clips.get(i).take().name()), workspace.resolve(part)));
				parts.add("file '" + part + "'");
				cut.accept(i + 1);
			}

			Path list = Files.write(workspace.resolve("parts.txt"), parts);
			Path joined = workspace.resolve("joined.mp4");
			double seconds = clips.stream().mapToDouble(clip -> (double) frames(clip) / fps).sum();
			ffmpeg.run(joinArguments(list, music, seconds, joined));
			Files.move(joined, output);
			return seconds;
		} finally {
			delete(workspace);
		}
	}

	/** Small pictures from the whole video in one JPEG, one every few seconds. */
	public byte[] preview(Path video, double step, int columns, int rows) throws IOException, InterruptedException {
		Path picture = Files.createTempFile(video.getParent(), ".preview", ".jpg");

		try {
			String filter = String.format(Locale.ROOT, "fps=%.6f:start_time=0:round=down,scale=%d:-2,tile=%dx%d:padding=4",
					1 / step, PREVIEW_WIDTH, columns, rows);
			ffmpeg.run(List.of("-i", video.toString(), "-vf", filter, "-frames:v", "1", "-q:v", "4", picture.toString()));
			return Files.readAllBytes(picture);
		} finally {
			Files.delete(picture);
		}
	}

	private List<String> cutArguments(Clip clip, Path take, Path output) {
		List<String> arguments = new ArrayList<>(List.of("-ss", number(clip.start()), "-i", take.toString()));
		clip.picture().ifPresent(picture -> arguments.addAll(List.of("-loop", "1", "-framerate", String.valueOf(fps), "-i", picture.toString())));
		arguments.addAll(List.of("-filter_complex", filter(clip), "-map", "[out]", "-frames:v", String.valueOf(frames(clip))));
		arguments.addAll(ffmpeg.finishedOptions());
		arguments.addAll(Color.TAGS);
		arguments.addAll(List.of("-video_track_timescale", String.valueOf(fps * 1000), output.toString()));
		return arguments;
	}

	private String filter(Clip clip) {
		double length = (double) frames(clip) / fps;
		StringBuilder filter = new StringBuilder(String.format(Locale.ROOT,
				"[0:v]fps=%d,scale=%d:%d:force_original_aspect_ratio=increase:flags=lanczos,crop=%d:%d,setsar=1",
				fps, width, height, width, height));

		if (clip.picture().isPresent()) {
			filter.append(String.format(Locale.ROOT,
					"[video];[1:v]format=rgba,scale=%d:-2:flags=lanczos,fade=in:st=%s:d=%s:alpha=1[picture];"
							+ "[video][picture]overlay=(W-w)/2:(H-h)/2",
					Math.round(width * PICTURE_WIDTH), number(PICTURE_DELAY), number(PICTURE_FADE)));
		}

		if (clip.fadeIn() > 0) {
			filter.append(",fade=in:st=0:d=").append(number(clip.fadeIn()));
		}

		if (clip.fadeOut() > 0) {
			filter.append(",fade=out:st=").append(number(length - clip.fadeOut())).append(":d=").append(number(clip.fadeOut()));
		}

		return filter.append(",format=yuv420p[out]").toString();
	}

	private static List<String> joinArguments(Path list, Optional<Music> music, double seconds, Path output) {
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

	private int frames(Clip clip) {
		return (int) Math.round(clip.length() * fps);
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
