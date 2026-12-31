package io.github.wrrfsub.onetake.video;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ShortBuffer;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MusicTest {
	private static final int RATE = 11_025;

	@ParameterizedTest
	@CsvSource({"100, 0.30", "128, 0.00", "84, 0.52", "93.7, 0.11"})
	void findsTheBeat(double beatsPerMinute, double firstBeat) {
		double beat = 60 / beatsPerMinute;
		Random noise = new Random(1);
		short[] sound = new short[40 * RATE];

		for (int i = 0; i < sound.length; i++) {
			double sinceBeat = ((double) i / RATE - firstBeat + beat) % beat;
			double drum = Math.sin(2 * Math.PI * 70 * sinceBeat) * Math.exp(-sinceBeat * 18);
			sound[i] = (short) (12_000 * drum + 600 * noise.nextGaussian());
		}

		Music music = Music.analyze(ShortBuffer.wrap(sound));

		assertEquals(40, music.seconds(), 0.01);
		double lastBeat = firstBeat + Math.floor((40 - firstBeat) / beat) * beat;
		double found = music.beat().orElseThrow();
		double nearest = music.firstBeat() + Math.round((lastBeat - music.firstBeat()) / found) * found;
		assertEquals(beat, found, 0.002);
		assertEquals(lastBeat, nearest, 0.05);
	}

	@Test
	void admitsThatNoiseHasNoBeat() {
		Random noise = new Random(1);
		short[] sound = new short[20 * RATE];

		for (int i = 0; i < sound.length; i++) {
			sound[i] = (short) (3000 * noise.nextGaussian());
		}

		assertTrue(Music.analyze(ShortBuffer.wrap(sound)).beat().isEmpty());
	}

	@Test
	void hearsWhereItGetsLoud() {
		short[] sound = new short[8 * RATE];

		for (int i = 4 * RATE; i < sound.length; i++) {
			sound[i] = (short) (i % 50 * 400);
		}

		assertEquals(List.of(0, 0, 9, 9), Music.analyze(ShortBuffer.wrap(sound)).loudness());
	}
}
