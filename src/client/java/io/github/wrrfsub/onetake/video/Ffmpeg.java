package io.github.wrrfsub.onetake.video;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

/** The ffmpeg program and the best H.264 encoder it has on this computer. */
public final class Ffmpeg {
	private static final int ERROR_LINES = 8;
	private static final List<Encoder> ENCODERS = List.of(
			new Encoder(
					List.of("-c:v", "libx264", "-preset", "veryfast", "-crf", "14"),
					List.of("-c:v", "libx264", "-preset", "medium", "-crf", "18")),
			new Encoder(
					List.of("-c:v", "h264_videotoolbox", "-b:v", "60M"),
					List.of("-c:v", "h264_videotoolbox", "-b:v", "25M")),
			new Encoder(
					List.of("-c:v", "h264_mf", "-b:v", "60M"),
					List.of("-c:v", "h264_mf", "-b:v", "25M")),
			new Encoder(
					List.of("-c:v", "libopenh264", "-b:v", "60M"),
					List.of("-c:v", "libopenh264", "-b:v", "25M")));

	/**
	 * @param raw options for takes, which are encoded while filming and cut again later
	 * @param finished options for the video people watch
	 */
	private record Encoder(List<String> raw, List<String> finished) {
	}

	private static Ffmpeg found;

	private final String program;
	private final Encoder encoder;

	private Ffmpeg(String program, Encoder encoder) {
		this.program = program;
		this.encoder = encoder;
	}

	/** Prefers the ffmpeg in the given folder to the one that is installed. Only searches until it finds one. */
	public static synchronized Ffmpeg find(Path folder) throws IOException {
		if (found == null) {
			found = search(folder);
		}

		return found;
	}

	private static Ffmpeg search(Path folder) throws IOException {
		boolean windows = System.getProperty("os.name").toLowerCase(Locale.ROOT).startsWith("windows");
		String bundled = folder.resolve(windows ? "ffmpeg.exe" : "ffmpeg").toString();
		String program = Stream.of(bundled, "ffmpeg").filter(Ffmpeg::starts).findFirst().orElseThrow(() -> new IOException(
				"OneTake needs ffmpeg to write videos. Install it, or put the ffmpeg program into " + folder + "."));

		for (Encoder encoder : ENCODERS) {
			if (works(program, encoder)) {
				return new Ffmpeg(program, encoder);
			}
		}

		throw new IOException("The ffmpeg on this computer can't write H.264 video. Put a full build into " + folder + ".");
	}

	List<String> rawOptions() {
		return encoder.raw();
	}

	List<String> finishedOptions() {
		return encoder.finished();
	}

	/** Starts ffmpeg with an open input. Its errors go to the log. */
	Process open(List<String> arguments, Path log) throws IOException {
		return new ProcessBuilder(command(program, arguments))
				.redirectOutput(ProcessBuilder.Redirect.DISCARD)
				.redirectError(log.toFile())
				.start();
	}

	void run(List<String> arguments) throws IOException, InterruptedException {
		run(program, arguments, null);
	}

	/** @param folder where files are that arguments only call by their name */
	void run(List<String> arguments, Path folder) throws IOException, InterruptedException {
		run(program, arguments, folder.toFile());
	}

	/** Starts to decode the sound of a file to 16 bit stereo samples. */
	public Process play(Path file, double start, int sampleRate) throws IOException {
		return new ProcessBuilder(command(program, List.of("-ss", String.valueOf(start), "-i", file.toString(),
				"-vn", "-ac", "2", "-ar", String.valueOf(sampleRate), "-f", "s16le", "-")))
				.redirectError(ProcessBuilder.Redirect.DISCARD)
				.start();
	}

	/** Runs ffmpeg and returns what it writes to its output. */
	byte[] read(List<String> arguments) throws IOException, InterruptedException {
		Process process = new ProcessBuilder(command(program, arguments)).redirectError(ProcessBuilder.Redirect.DISCARD).start();

		try (InputStream output = process.getInputStream()) {
			process.getOutputStream().close();
			byte[] bytes = output.readAllBytes();

			if (process.waitFor() != 0) {
				throw new IOException("ffmpeg can't read this file");
			}

			return bytes;
		} finally {
			process.destroy();
		}
	}

	/** Reads a picture of any kind. */
	public BufferedImage picture(Path file) throws IOException, InterruptedException {
		BufferedImage picture = ImageIO.read(new ByteArrayInputStream(
				read(List.of("-i", file.toString(), "-frames:v", "1", "-pix_fmt", "rgba", "-c:v", "png", "-f", "image2pipe", "-"))));

		if (picture == null) {
			throw new IOException("ffmpeg can't read " + file.getFileName());
		}

		return picture;
	}

	/** Small pictures from a whole video next to each other. */
	public BufferedImage strip(Path file, double seconds, int pictures, int width, int height) throws IOException, InterruptedException {
		String filter = String.format(Locale.ROOT, "fps=%.6f:round=up,scale=%d:%d,tile=%dx1", pictures / seconds, width, height, pictures);
		return ImageIO.read(new ByteArrayInputStream(
				read(List.of("-i", file.toString(), "-vf", filter, "-frames:v", "1", "-c:v", "png", "-f", "image2pipe", "-"))));
	}

	static String lastLines(String log) {
		List<String> lines = log.strip().lines().toList();
		return String.join("\n", lines.subList(Math.max(0, lines.size() - ERROR_LINES), lines.size()));
	}

	private static void run(String program, List<String> arguments, File folder) throws IOException, InterruptedException {
		Process process = new ProcessBuilder(command(program, arguments)).directory(folder).redirectErrorStream(true).start();

		try (InputStream output = process.getInputStream()) {
			process.getOutputStream().close();
			String log = new String(output.readAllBytes(), StandardCharsets.UTF_8);

			if (process.waitFor() != 0) {
				throw new IOException("ffmpeg failed: " + lastLines(log));
			}
		} finally {
			process.destroy();
		}
	}

	private static List<String> command(String program, List<String> arguments) {
		List<String> command = new ArrayList<>(List.of(program, "-hide_banner", "-loglevel", "error", "-y"));
		command.addAll(arguments);
		return command;
	}

	private static boolean starts(String program) {
		return succeeds(program, List.of("-version"));
	}

	private static boolean works(String program, Encoder encoder) {
		List<String> arguments = new ArrayList<>(List.of("-f", "lavfi", "-i", "color=size=320x240:rate=30", "-frames:v", "2"));
		arguments.addAll(encoder.raw());
		arguments.addAll(List.of("-pix_fmt", "yuv420p", "-f", "null", "-"));
		return succeeds(program, arguments);
	}

	private static boolean succeeds(String program, List<String> arguments) {
		try {
			run(program, arguments, null);
			return true;
		} catch (IOException e) {
			return false;
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new UncheckedIOException(new IOException("Interrupted while looking for ffmpeg", e));
		}
	}
}
