package io.github.wrrfsub.onetake.video;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.IntConsumer;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

import io.github.wrrfsub.onetake.project.Fade;
import io.github.wrrfsub.onetake.project.Look;
import io.github.wrrfsub.onetake.project.Sound;
import io.github.wrrfsub.onetake.project.Text;
import io.github.wrrfsub.onetake.project.Transition;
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

	/**
	 * @param start where in the file the music starts, in seconds
	 * @param volume 1 is as loud as the file
	 */
	public record Soundtrack(Path file, double start, double fadeOut, double volume) {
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

				Optional<Path> before = Optional.empty();

				if (i > 0 && clip.transition() == Transition.DISSOLVE) {
					before = Optional.of(workspace.resolve("before.png"));
					ffmpeg.run(List.of("-sseof", "-0.5", "-i", workspace.resolve(i - 1 + ".mp4").toString(), "-update", "1", before.get().toString()));
				}

				ffmpeg.run(cutArguments(clip, card, before, clipFrames, workspace.resolve(part)), workspace);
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

	/** @param before the last picture of the clip before, if this one starts with it */
	private List<String> cutArguments(Clip clip, Optional<Path> card, Optional<Path> before, int frames, Path output) {
		List<String> arguments = new ArrayList<>(List.of("-i", clip.take().toString()));
		Stream.of(card, before).flatMap(Optional::stream)
				.forEach(picture -> arguments.addAll(List.of("-loop", "1", "-framerate", String.valueOf(fps), "-i", picture.toString())));
		arguments.addAll(List.of("-filter_complex", filter(clip, before.isPresent(), (double) frames / fps), "-map", "[out]", "-frames:v", String.valueOf(frames)));
		arguments.addAll(ffmpeg.finishedOptions());
		arguments.addAll(Color.TAGS);
		arguments.addAll(List.of("-video_track_timescale", String.valueOf(fps * 1000), output.toString()));
		return arguments;
	}

	private String filter(Clip clip, boolean dissolves, double length) {
		StringBuilder filter = new StringBuilder(String.format(Locale.ROOT,
				"[0:v]fps=%d,scale=%d:%d:force_original_aspect_ratio=increase:flags=lanczos,crop=%d:%d,setsar=1",
				fps, width, height, width, height));

		if (clip.look() != Look.NONE) {
			filter.append(",lut3d=").append(LOOK_FILE).append(",scale=out_color_matrix=bt709:out_range=tv");
		}

		filter.append(zoom(clip, length));

		if (clip.card().isPresent()) {
			double fade = clip.text().style().fade();
			double start = clip.text().startIn(length);
			filter.append(String.format(Locale.ROOT,
					"[video];[1:v]format=rgba,fade=in:st=%s:d=%s:alpha=1,fade=out:st=%s:d=%s:alpha=1%s[card];[video][card]overlay=x=(W-w)/2:y=(H-h)/2",
					number(start), number(fade), number(Math.max(0, clip.text().endIn(length) - fade)), number(fade), jump(clip.text().style(), start)));
		}

		if (dissolves) {
			filter.append(String.format(Locale.ROOT, "[new];[%d:v]format=rgba,fade=out:st=0:d=%s:alpha=1[old];[new][old]overlay",
					clip.card().isPresent() ? 2 : 1, number(Transition.dissolveSeconds())));
		}

		filter.append(fade("in", clip.fadeIn(), 0)).append(fade("out", clip.fadeOut(), length - clip.fadeOut().seconds()));
		return filter.append(",format=yuv420p[out]").toString();
	}

	/** The same as {@link Transition#zoom}. */
	private String zoom(Clip clip, double length) {
		if (clip.transition() != Transition.ZOOM && clip.next() != Transition.ZOOM) {
			return "";
		}

		String start = clip.transition() == Transition.ZOOM ? "pow(clip(1-in_time/" + number(Transition.zoomSeconds()) + ",0,1),3)" : "0";
		String end = clip.next() == Transition.ZOOM ? "pow(clip(1-(" + number(length) + "-in_time)/" + number(Transition.zoomSeconds()) + ",0,1),3)" : "0";
		return String.format(Locale.ROOT, ",zoompan=z='1+%s*max(%s,%s)':x='iw/2-iw/zoom/2':y='ih/2-ih/zoom/2':d=1:s=%dx%d:fps=%d,setsar=1",
				number(Transition.zoomAmount()), start, end, width, height, fps);
	}

	/** The same as {@link Text#scaleAt}. */
	private static String jump(Text.Style style, double start) {
		if (style.jump() == 0) {
			return "";
		}

		String scale = String.format(Locale.ROOT, "(1+%s*pow(clip(1-(t-%s)/%s,0,1),3))", number(style.jump()), number(start), number(style.settle()));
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
			String volume = ",volume=" + number(track.volume() * (sounds.isPresent() ? MUSIC_UNDER_SOUNDS : 1));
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
