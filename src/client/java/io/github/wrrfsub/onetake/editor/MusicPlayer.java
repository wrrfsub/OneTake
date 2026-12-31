package io.github.wrrfsub.onetake.editor;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.github.wrrfsub.onetake.video.Ffmpeg;

/** Plays the music while the video is previewed. */
final class MusicPlayer {
	private static final Logger LOGGER = LoggerFactory.getLogger("onetake");
	private static final int SAMPLE_RATE = 44_100;
	private static final int FRAME_BYTES = 4;
	private static final int BUFFER = SAMPLE_RATE / 10 * FRAME_BYTES;

	private volatile Thread playing;

	/** @param programs where ffmpeg may be */
	void play(Path programs, Path file, double start) {
		playing = Thread.ofPlatform().daemon().name("OneTake music").unstarted(() -> run(programs, file, start));
		playing.start();
	}

	void stop() {
		playing = null;
	}

	private void run(Path programs, Path file, double start) {
		AudioFormat format = new AudioFormat(SAMPLE_RATE, 16, 2, true, false);

		try (SourceDataLine line = AudioSystem.getSourceDataLine(format)) {
			Process decoder = Ffmpeg.find(programs).play(file, start, SAMPLE_RATE);

			try (InputStream sound = decoder.getInputStream()) {
				line.open(format, BUFFER);
				line.start();
				byte[] buffer = new byte[BUFFER / 4];
				int length;

				while (playing == Thread.currentThread() && (length = sound.readNBytes(buffer, 0, buffer.length)) > 0) {
					line.write(buffer, 0, length - length % FRAME_BYTES);
				}
			} finally {
				decoder.destroy();
			}
		} catch (IOException | LineUnavailableException | IllegalArgumentException e) {
			LOGGER.warn("OneTake can't play {}", file, e);
		}
	}
}
