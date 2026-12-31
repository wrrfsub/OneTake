package io.github.wrrfsub.onetake.sound;

import java.util.Arrays;
import java.util.Random;

/** Notes and drums, calculated instead of recorded, so that they belong to whoever uses them. */
final class Instruments {
	private static final double TAU = 2 * Math.PI;

	private final Random random;

	Instruments(Random random) {
		this.random = random;
	}

	private interface Wave {
		double at(double second);
	}

	private static float[] sound(double seconds, Wave wave) {
		float[] samples = new float[(int) (seconds * Mix.RATE)];

		for (int i = 0; i < samples.length; i++) {
			samples[i] = (float) wave.at((double) i / Mix.RATE);
		}

		return samples;
	}

	private static double hertz(double note) {
		return 440 * Math.pow(2, (note - 69) / 12);
	}

	/** Lets a sound begin and end softly, because it clicks otherwise. */
	private static double envelope(double second, double seconds, double attack, double release) {
		return Math.min(1, second / attack) * Math.clamp((seconds - second) / release, 0, 1);
	}

	/** @return a saw that isn't as harsh as a real one */
	private static double saw(double turns) {
		return 2 * (turns - Math.floor(turns)) - 1;
	}

	private float[] noise(double seconds) {
		return sound(seconds, second -> random.nextGaussian());
	}

	private static float[] shaped(float[] samples, Wave volume) {
		for (int i = 0; i < samples.length; i++) {
			samples[i] *= (float) volume.at((double) i / Mix.RATE);
		}

		return samples;
	}

	private static float[] sum(float[] first, float[] second) {
		float[] longer = first.length >= second.length ? first : second;
		float[] shorter = longer == first ? second : first;

		for (int i = 0; i < shorter.length; i++) {
			longer[i] += shorter[i];
		}

		return longer;
	}

	float[] piano(double note, double strength, double seconds) {
		double base = hertz(note);

		return sound(seconds, second -> {
			double sample = 0;

			for (int k = 1; k <= 8 && base * k < 9000; k++) {
				double hertz = base * k * (1 + 0.00035 * k * k);
				double volume = Math.pow(strength, 0.5 * k) * Math.pow(k, -1.7) * Math.exp(-second * (0.55 + 0.32 * k) * Math.pow(base / 260, 0.45));
				sample += volume * (Math.sin(TAU * hertz * second + k) + 0.6 * Math.sin(TAU * hertz * 1.0012 * second));
			}

			return sample * envelope(second, seconds, 0.006, 0.4);
		});
	}

	/** Strings that play a chord. Each call sounds a bit different, so two of them make it wide. */
	float[] pad(int[] notes, double seconds, double brightnessFrom, double brightnessTo) {
		int voices = notes.length * 2;
		double[] pitches = new double[voices];
		double[] phases = random.doubles(voices).toArray();

		for (int i = 0; i < voices; i++) {
			pitches[i] = hertz(notes[i / 2] + (i % 2 == 0 ? -0.06 : 0.05) + random.nextGaussian() * 0.015);
		}

		float[] sound = sound(seconds, second -> {
			double sample = 0;

			for (int i = 0; i < voices; i++) {
				sample += saw(pitches[i] * second + phases[i]);
			}

			return sample / notes.length * envelope(second, seconds, Math.min(1.2, seconds / 3), Math.min(1.5, seconds / 3));
		});
		return Filter.lowPass(sound, brightnessFrom, brightnessTo);
	}

	float[] lead(double note, double seconds) {
		double length = seconds + 0.25;
		double[] phases = random.doubles(3).toArray();
		float[] sound = sound(length, second -> {
			double sample = 0;

			for (int i = 0; i < 3; i++) {
				double vibrato = 1 + 0.002 * Math.sin(TAU * 5.2 * second) * Math.min(1, second / 0.35);
				sample += saw(hertz(note + (i - 1) * 0.075) * vibrato * second + phases[i]);
			}

			return sample * envelope(second, length, 0.03, 0.25);
		});
		return Filter.lowPass(sound, 2600);
	}

	float[] pluck(double note) {
		double base = hertz(note);

		return sound(0.55, second -> {
			double sample = 0;

			for (int k = 1; k < 8; k++) {
				sample += Math.sin(TAU * base * k * second) / k * Math.exp(-second * (5 + 3.4 * k));
			}

			return sample * envelope(second, 0.55, 0.002, 0.05);
		});
	}

	/** The bell of many fast short videos. */
	float[] cowbell(double note) {
		double base = hertz(note);
		float[] sound = sound(0.42, second -> (Math.signum(Math.sin(TAU * base * second)) + 0.8 * Math.signum(Math.sin(TAU * base * 1.504 * second)))
				* Math.exp(-second * 9) * envelope(second, 0.42, 0.001, 0.05));
		return Filter.highPass(Filter.lowPass(sound, 5200), 350);
	}

	float[] bass(double note, double seconds) {
		double base = hertz(note);
		return sound(seconds, second -> (Math.sin(TAU * base * second) + 0.35 * Math.tanh(3 * Math.sin(TAU * base * second)))
				* envelope(second, seconds, 0.015, Math.min(0.25, seconds / 3)));
	}

	/** A deep bass that is so loud that it breaks up. */
	float[] hardBass(double note, double seconds) {
		double base = hertz(note);
		return sound(seconds, second -> Math.tanh(3.2 * Math.sin(TAU * (base * second + 1.1 * (1 - Math.exp(-second * 22)))))
				* Math.exp(-second * 0.9) * envelope(second, seconds, 0.003, Math.min(0.12, seconds / 3)));
	}

	float[] kick() {
		return sound(0.5, second -> Math.sin(TAU * (46 * second + 9 * (1 - Math.exp(-second * 28)))) * Math.exp(-second * 8) * envelope(second, 0.5, 0.001, 0.05));
	}

	float[] drum() {
		float[] skin = sound(1.2, second -> Math.sin(TAU * (58 * second + 3 * (1 - Math.exp(-second * 16)))) * Math.exp(-second * 4.5));
		return sum(skin, shaped(Filter.lowPass(noise(0.3), 900), second -> 0.9 * Math.exp(-second * 22)));
	}

	float[] snare() {
		float[] wires = shaped(Filter.highPass(noise(0.24), 900), second -> 0.7 * Math.exp(-second * 19));
		return sum(wires, sound(0.24, second -> 0.6 * Math.sin(TAU * (185 * second + 3 * (1 - Math.exp(-second * 50)))) * Math.exp(-second * 24)));
	}

	float[] clap() {
		return shaped(Filter.lowPass(Filter.highPass(noise(0.3), 800), 7000), second -> second < 0.03
				? 1 - second % 0.01 / 0.012 : Math.exp(-(second - 0.03) * 17));
	}

	float[] hat(boolean open) {
		return shaped(Filter.highPass(noise(open ? 0.22 : 0.05), 7000), second -> Math.exp(-second * (open ? 14 : 70)));
	}

	float[] shaker() {
		return shaped(Filter.highPass(noise(0.09), 4000), second -> Math.pow(Math.sin(Math.PI * second / 0.09), 2));
	}

	float[] boom() {
		float[] deep = sound(2.6, second -> Math.sin(TAU * (33 * second + 14 * (1 - Math.exp(-second * 9)))) * Math.exp(-second * 1.9) * envelope(second, 2.6, 0.003, 0.4));
		return sum(deep, shaped(Filter.lowPass(noise(3), 5200), second -> 0.13 * Math.exp(-second * 1.7) * envelope(second, 3, 0.002, 0.5)));
	}

	/** Air that gets louder until the end. */
	float[] swell(double seconds) {
		return shaped(Filter.lowPass(noise(seconds), 500, 6500), second -> Math.pow(second / seconds, 3));
	}

	float[] whoosh() {
		float[] air = noise(0.9);
		int middle = (int) (0.4 * Mix.RATE);
		float[] rising = Filter.lowPass(Arrays.copyOfRange(air, 0, middle), 300, 4200);
		float[] falling = Filter.lowPass(Arrays.copyOfRange(air, middle, air.length), 4200, 250);
		System.arraycopy(rising, 0, air, 0, middle);
		System.arraycopy(falling, 0, air, middle, falling.length);
		return shaped(air, second -> second < 0.4 ? Math.pow(second / 0.4, 2.2) : Math.exp(-(second - 0.4) * 8));
	}

	float[] hit() {
		float[] body = sound(0.7, second -> Math.sin(TAU * (52 * second + 7 * (1 - Math.exp(-second * 30)))) * Math.exp(-second * 6));
		return sum(body, shaped(Filter.lowPass(noise(0.35), 3800), second -> 0.8 * Math.exp(-second * 26)));
	}

	float[] shutter() {
		return shaped(Filter.highPass(noise(0.16), 1800), second -> Math.exp(-second * 160) + (second > 0.075 ? 0.8 * Math.exp(-(second - 0.075) * 130) : 0));
	}
}
