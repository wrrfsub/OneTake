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
import io.github.wrrfsub.onetake.project.Look;
import io.github.wrrfsub.onetake.project.Sound;
import io.github.wrrfsub.onetake.project.Text;
import io.github.wrrfsub.onetake.sound.Mix;
import io.github.wrrfsub.onetake.sound.Stinger;

/**
 * Cuts clips and music to a finished video. The clips are encoded one after the other and joined at the end, because
 * decoding all of them at once takes more memory than many computers have left next to Minecraft.
 */
public final class Montage {
	private static final int PREVIEW_WIDTH = 400;
	private static final String LOOK_FILE = "look.cube";
	private static final int LOOK_STEPS = 33;
	private static final double MUSIC_UNDER_SOUNDS = 0.8;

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

				if (clip.look() != Look.NONE) {
					Files.writeString(workspace.resolve(LOOK_FILE), table(clip.look()));
				}

				ffmpeg.run(cutArguments(clip, card, clipFrames, workspace.resolve(part)), workspace);
				parts.add("file '" + part + "'");
				cut.accept(i + 1);
			}

			Path list = Files.write(workspace.resolve("parts.txt"), parts);
			Path joined = workspace.resolve("joined.mp4");
			double seconds = (double) frames / fps;
			ffmpeg.run(joinArguments(list, sounds(clips, seconds, workspace), music, seconds, joined));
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

		if (clip.look() != Look.NONE) {
			filter.append(",lut3d=").append(LOOK_FILE).append(",scale=out_color_matrix=bt709:out_range=tv");
		}

		if (clip.card().isPresent()) {
			Text.Style style = clip.style();
			filter.append(String.format(Locale.ROOT,
					"[video];[1:v]format=rgba,fade=in:st=%s:d=%s:alpha=1,fade=out:st=%s:d=%s:alpha=1%s[card];[video][card]overlay=x=(W-w)/2:y=(H-h)/2",
					number(style.delay()), number(style.fade()), number(Math.max(0, length - style.fade())), number(style.fade()), jump(style)));
		}

		filter.append(fade("in", clip.fadeIn(), 0)).append(fade("out", clip.fadeOut(), length - clip.fadeOut().seconds()));
		return filter.append(",format=yuv420p[out]").toString();
	}

	/** The same as {@link Text.Style#scaleAt}. */
	private static String jump(Text.Style style) {
		if (style.jump() == 0) {
			return "";
		}

		String scale = String.format(Locale.ROOT, "(1+%s*pow(clip(1-(t-%s)/%s,0,1),3))", number(style.jump()), number(style.delay()), number(style.settle()));
		return ",scale=w='2*trunc(iw*" + scale + "/2)':h='2*trunc(ih*" + scale + "/2)':eval=frame";
	}

	/** What a look makes of each colour, as ffmpeg reads it. */
	private static String table(Look look) {
		StringBuilder table = new StringBuilder("LUT_3D_SIZE " + LOOK_STEPS + "\n");
		double last = LOOK_STEPS - 1;

		for (int blue = 0; blue < LOOK_STEPS; blue++) {
			for (int green = 0; green < LOOK_STEPS; green++) {
				for (int red = 0; red < LOOK_STEPS; red++) {
					double[] color = look.apply(red / last, green / last, blue / last);
					table.append(String.format(Locale.ROOT, "%.5f %.5f %.5f\n", color[0], color[1], color[2]));
				}
			}
		}

		return table.toString();
	}

	/** @return a file with the sounds of all cuts, if there are any */
	private static Optional<Path> sounds(List<Clip> clips, double seconds, Path workspace) throws IOException {
		if (clips.stream().allMatch(clip -> clip.sound() == Sound.NONE)) {
			return Optional.empty();
		}

		Mix mix = new Mix(seconds);
		double start = 0;

		for (Clip clip : clips) {
			Stinger.add(mix, clip.sound(), start);
			start += clip.length();
		}

		Path file = workspace.resolve("sounds.wav");
		mix.write(file, 0);
		return Optional.of(file);
	}

	private static String fade(String direction, Fade fade, double start) {
		return fade.seconds() <= 0 ? ""
				: String.format(Locale.ROOT, ",fade=%s:st=%s:d=%s:color=0x%06X", direction, number(start), number(fade.seconds()), fade.color());
	}

	private static List<String> joinArguments(Path list, Optional<Path> sounds, Optional<Soundtrack> music, double seconds, Path output) {
		List<String> arguments = new ArrayList<>(List.of("-f", "concat", "-safe", "0", "-i", list.toString()));
		List<String> tracks = new ArrayList<>();
		String filter = "";

		if (music.isPresent()) {
			Soundtrack track = music.get();
			arguments.addAll(List.of("-ss", number(track.start()), "-i", track.file().toString()));
			String fade = track.fadeOut() > 0
					? ",afade=out:st=" + number(seconds - track.fadeOut()) + ":d=" + number(track.fadeOut())
					: "";
			String volume = sounds.isPresent() ? ",volume=" + number(MUSIC_UNDER_SOUNDS) : "";
			filter += "[1:a]aformat=sample_rates=48000:channel_layouts=stereo,apad" + fade + volume + "[music];";
			tracks.add("[music]");
		}

		if (sounds.isPresent()) {
			arguments.addAll(List.of("-i", sounds.get().toString()));
			filter += "[" + (tracks.size() + 1) + ":a]apad[sounds];";
			tracks.add("[sounds]");
		}

		if (!tracks.isEmpty()) {
			filter += String.join("", tracks) + "amix=inputs=" + tracks.size() + ":normalize=0,alimiter=limit=0.95:level=0[sound]";
			arguments.addAll(List.of("-filter_complex", filter, "-map", "0:v", "-map", "[sound]", "-c:a", "aac", "-b:a", "256k", "-t", number(seconds)));
		}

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
