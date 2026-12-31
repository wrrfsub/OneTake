package io.github.wrrfsub.onetake.video;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.OptionalDouble;

/**
 * What there is to know about a piece of music before cutting to it.
 *
 * @param beat seconds between two beats, or empty without a steady beat
 * @param firstBeat when the first beat is, in seconds
 * @param loudness from 0 to 9, one for every {@value #LOUDNESS_STEP} seconds
 * @param wave the same, but one for every {@value #WAVE_STEP} seconds
 */
public record Music(double seconds, OptionalDouble beat, double firstBeat, List<Integer> loudness, List<Integer> wave) {
	public static final int LOUDNESS_STEP = 2;
	public static final double WAVE_STEP = 0.1;

	private static final int SAMPLE_RATE = 11_025;
	private static final int HOP = 128;
	private static final double STEP = (double) HOP / SAMPLE_RATE;
	private static final int MAX_SECONDS = 900;
	private static final double BASS_SMOOTHING = 0.08;
	private static final double SILENCE = 1.0E-5;
	private static final double SHORTEST_BEAT = 60.0 / 180;
	private static final double LONGEST_BEAT = 60.0 / 70;
	private static final double USUAL_BEAT = 60.0 / 115;
	private static final double BEAT_PRECISION = 0.0002;
	private static final double STEADY = 2.6;

	private record Rhythm(double beat, double firstBeat, double strength) {
	}

	public static Music listen(Ffmpeg ffmpeg, Path file) throws IOException, InterruptedException {
		byte[] sound = ffmpeg.read(List.of("-i", file.toString(), "-t", String.valueOf(MAX_SECONDS),
				"-vn", "-ac", "1", "-ar", String.valueOf(SAMPLE_RATE), "-f", "s16le", "-"));
		return analyze(ByteBuffer.wrap(sound).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer());
	}

	static Music analyze(ShortBuffer sound) {
		int hops = sound.remaining() / HOP;
		double[] bass = new double[hops];
		double[] rest = new double[hops];
		double low = 0;

		for (int i = 0; i < hops * HOP; i++) {
			double sample = sound.get(i) / 32_768.0;
			low += BASS_SMOOTHING * (sample - low);
			bass[i / HOP] += low * low / HOP;
			rest[i / HOP] += (sample - low) * (sample - low) / HOP;
		}

		Rhythm rhythm = rhythm(attacks(bass, rest));
		OptionalDouble beat = rhythm.strength() > STEADY ? OptionalDouble.of(rhythm.beat()) : OptionalDouble.empty();
		return new Music((double) sound.remaining() / SAMPLE_RATE, beat, rhythm.firstBeat(),
				loudness(bass, rest, LOUDNESS_STEP), loudness(bass, rest, WAVE_STEP));
	}

	/** How much louder every moment is than the one before. */
	private static double[] attacks(double[] bass, double[] rest) {
		double[] attacks = new double[bass.length];

		for (int i = 1; i < attacks.length; i++) {
			attacks[i] = rise(bass, i) + rise(rest, i);
		}

		return attacks;
	}

	private static double rise(double[] power, int i) {
		return Math.max(0, Math.log((power[i] + SILENCE) / (power[i - 1] + SILENCE)));
	}

	/** Lays evenly spaced beats over the music and keeps the spacing and start that hit the strongest attacks. */
	private static Rhythm rhythm(double[] attacks) {
		double average = 0;

		for (double attack : attacks) {
			average += attack / attacks.length;
		}

		Rhythm best = new Rhythm(USUAL_BEAT, 0, 0);

		if (average == 0) {
			return best;
		}

		double precision = Math.max(BEAT_PRECISION, STEP * STEP / (attacks.length * STEP));

		for (double beat = SHORTEST_BEAT; beat <= LONGEST_BEAT; beat += precision) {
			double octaves = Math.log(beat / USUAL_BEAT) / Math.log(2);
			double preference = Math.exp(-octaves * octaves / 2);

			for (double start = 0; start < beat; start += STEP) {
				double strength = strength(attacks, beat, start) / average * preference;

				if (strength > best.strength()) {
					best = new Rhythm(beat, start, strength);
				}
			}
		}

		return best;
	}

	private static double strength(double[] attacks, double beat, double start) {
		double sum = 0;
		int beats = 0;

		for (double time = start; time < (attacks.length - 1) * STEP; time += beat) {
			int hop = (int) Math.round(time / STEP);
			sum += attacks[hop];
			beats++;
		}

		return sum / Math.max(1, beats);
	}

	private static List<Integer> loudness(double[] bass, double[] rest, double step) {
		double hopsPerStep = step / STEP;
		double[] levels = new double[Math.max(1, (int) Math.round(bass.length / hopsPerStep))];

		for (int i = 0; i < bass.length; i++) {
			levels[Math.min((int) (i / hopsPerStep), levels.length - 1)] += bass[i] + rest[i];
		}

		double loudest = Math.max(SILENCE, Arrays.stream(levels).max().orElse(0));
		return Arrays.stream(levels).mapToObj(level -> (int) Math.round(9 * Math.sqrt(level / loudest))).toList();
	}
}
