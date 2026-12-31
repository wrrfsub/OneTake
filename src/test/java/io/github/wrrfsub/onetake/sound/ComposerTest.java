package io.github.wrrfsub.onetake.sound;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class ComposerTest {
	private static final int HEADER = 44;
	private static final int BYTES = 4;

	@TempDir
	private Path folder;

	@ParameterizedTest
	@EnumSource(Song.Mood.class)
	void startsTheDropWithTheRightBar(Song.Mood mood) throws Exception {
		Song song = new Song(mood, 120, List.of(new Song.Part(Song.Kind.INTRO, 2), new Song.Part(Song.Kind.DROP, 1)), 3);
		Path file = folder.resolve("song.wav");
		Composer.compose(song).write(file, 0);
		ByteBuffer samples = ByteBuffer.wrap(Files.readAllBytes(file)).order(ByteOrder.LITTLE_ENDIAN);

		assertEquals(6, (double) (samples.capacity() - HEADER) / BYTES / Mix.RATE, 0.001);
		assertTrue(loudness(samples, 4, 5) > 1.5 * loudness(samples, 2, 3), "the drop isn't louder than what is before it");
		assertTrue(loudness(samples, 3.85, 3.98) < 0.5 * loudness(samples, 4, 5), "nothing happens before the drop");
	}

	@ParameterizedTest
	@ValueSource(doubles = {3, 15.5, 48, 200})
	void fitsAVideo(double seconds) {
		Song song = Song.lasting(seconds, Song.Mood.EPIC, 1);

		assertEquals(seconds, song.seconds(), 1.0E-6);
		assertTrue(song.parts().stream().anyMatch(part -> part.kind() == Song.Kind.DROP));
	}

	private static double loudness(ByteBuffer samples, double from, double to) {
		double sum = 0;
		int start = (int) (from * Mix.RATE);
		int end = (int) (to * Mix.RATE);

		for (int i = start; i < end; i++) {
			sum += Math.pow(samples.getShort(HEADER + i * BYTES), 2);
		}

		return Math.sqrt(sum / (end - start));
	}
}
