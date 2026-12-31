package io.github.wrrfsub.onetake.video;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.WritableByteChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import com.mojang.blaze3d.platform.NativeImage;

import io.github.wrrfsub.onetake.studio.FrameSink;

/** Encodes frames on its own thread. The game only waits when the encoder is more than a few frames behind. */
public final class VideoWriter implements FrameSink, AutoCloseable {
	private static final int MAX_WAITING_FRAMES = 4;

	private final Path file;
	private final Path unfinished;
	private final Path log;
	private final TakeReview review;
	private final int exposures;
	private final Process ffmpeg;
	private final WritableByteChannel input;
	private final Semaphore slots = new Semaphore(MAX_WAITING_FRAMES);
	private final ExecutorService encoder = Executors.newSingleThreadExecutor(
			Thread.ofPlatform().daemon().name("OneTake encoder").factory());
	private volatile IOException failure;
	private int received;

	/** @param exposures how many pictures are blended to each frame of the video */
	public VideoWriter(Ffmpeg ffmpeg, Path file, Path log, int width, int height, int fps, int exposures, TakeReview review)
			throws IOException {
		this.file = file;
		this.unfinished = file.resolveSibling(file.getFileName() + ".part");
		this.log = log;
		this.review = review;
		this.exposures = exposures;
		String blend = exposures == 1 ? "" : String.format(Locale.ROOT, "format=gbrp,tmix=frames=%1$d,select='eq(mod(n,%1$d),%2$d)',setpts=N/(%3$d*TB),",
				exposures, exposures - 1, fps);

		List<String> arguments = new ArrayList<>(List.of(
				"-f", "rawvideo", "-pixel_format", "rgba", "-video_size", width + "x" + height, "-framerate", String.valueOf(fps * exposures),
				"-i", "-", "-vf", blend + "scale=out_color_matrix=bt709:out_range=tv,format=yuv420p", "-r", String.valueOf(fps)));
		arguments.addAll(ffmpeg.rawOptions());
		arguments.addAll(Color.TAGS);
		arguments.addAll(List.of("-f", "mp4", unfinished.toString()));

		this.ffmpeg = ffmpeg.open(arguments, log);
		this.input = Channels.newChannel(this.ffmpeg.getOutputStream());
	}

	@Override
	public void accept(NativeImage image) throws IOException, InterruptedException {
		if (failure != null) {
			image.close();
			throw failure;
		}

		slots.acquire();
		encoder.execute(() -> encode(image));
	}

	/** Waits for the encoder and puts the file into its place. */
	public void finish() throws IOException, InterruptedException {
		encoder.shutdown();
		encoder.awaitTermination(Long.MAX_VALUE, TimeUnit.NANOSECONDS);

		if (failure == null) {
			closeInput();
		}

		if (failure != null) {
			throw failure;
		}

		Files.move(unfinished, file, StandardCopyOption.REPLACE_EXISTING);
	}

	/** Gives up on the video, unless it's finished. */
	@Override
	public void close() throws IOException {
		if (failure == null) {
			failure = new IOException("The video was cancelled");
		}

		encoder.shutdown();
		ffmpeg.destroy();
		ffmpeg.onExit().join();
		Files.deleteIfExists(unfinished);
	}

	private void encode(NativeImage image) {
		try (image) {
			if (failure == null) {
				ByteBuffer pixels = image.getPixelBytes();

				if (received++ % exposures == 0) {
					review.add(pixels);
				}

				input.write(pixels);
			}
		} catch (IOException e) {
			failure = explain(e);
		} finally {
			slots.release();
		}
	}

	private void closeInput() throws InterruptedException {
		try {
			input.close();
		} catch (IOException e) {
			failure = explain(e);
		}

		if (ffmpeg.waitFor() != 0) {
			failure = explain(null);
		}
	}

	private IOException explain(IOException cause) {
		String details;

		try {
			details = Ffmpeg.lastLines(Files.readString(log));
		} catch (IOException e) {
			details = "no log";
		}

		return new IOException("ffmpeg stopped while encoding: " + details, cause);
	}
}
