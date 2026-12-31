package io.github.wrrfsub.onetake.sound;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Puts sounds on top of each other, with a room around them, and writes the result to a WAV file. */
public final class Mix {
	public static final int RATE = 48_000;
	private static final double LOUDEST = 0.89;
	private static final double DRIVE = 1.45;
	private static final double RUMBLE = 28;
	private static final double ROOM = 0.35;
	private static final double ECHO_SECONDS = 2.4;
	private static final double DAMPING = 0.35;
	private static final int[] ECHOES = {1687, 2053, 2411, 2801, 3203, 3571, 3989, 4409};

	private final float[][] dry;
	private final float[][] wet;

	public Mix(double seconds) {
		int samples = (int) Math.ceil(seconds * RATE);
		dry = new float[2][samples];
		wet = new float[2][samples];
	}

	/**
	 * @param at in seconds. What would be before the start is left out
	 * @param pan from -1 for left to 1 for right
	 * @param room how much of it echoes
	 */
	void add(float[] sound, double at, double volume, double pan, double room) {
		double angle = (pan + 1) * Math.PI / 4;
		add(0, sound, at, volume * Math.cos(angle) * Math.sqrt(2), room);
		add(1, sound, at, volume * Math.sin(angle) * Math.sqrt(2), room);
	}

	private void add(int side, float[] sound, double at, double volume, double room) {
		int start = (int) Math.round(at * RATE);

		for (int i = Math.max(0, -start); i < sound.length && start + i < dry[side].length; i++) {
			double sample = sound[i] * volume;
			dry[side][start + i] += (float) sample;
			wet[side][start + i] += (float) (sample * room);
		}
	}

	/** Makes everything quieter for a moment. */
	void duck(double from, double to, double volume) {
		for (float[][] sides : new float[][][] {dry, wet}) {
			for (float[] side : sides) {
				for (int i = (int) (Math.max(0, from) * RATE); i < Math.min(side.length, to * RATE); i++) {
					side[i] *= (float) volume;
				}
			}
		}
	}

	/** @param fadeOut seconds at the end in which it gets quiet */
	public void write(Path file, double fadeOut) throws IOException {
		float[][] sides = mixed();
		int samples = sides[0].length;
		double loudest = 1.0E-9;

		for (float[] side : sides) {
			for (float sample : side) {
				loudest = Math.max(loudest, Math.abs(sample));
			}
		}

		double top = Math.tanh(DRIVE);
		ByteBuffer data = ByteBuffer.allocate(samples * 4).order(ByteOrder.LITTLE_ENDIAN);

		for (int i = 0; i < samples; i++) {
			double fade = fadeOut <= 0 ? 1 : Math.min(1, (samples - i) / (fadeOut * RATE));

			for (float[] side : sides) {
				data.putShort((short) (Math.tanh(side[i] / loudest * DRIVE) / top * LOUDEST * fade * Short.MAX_VALUE));
			}
		}

		try (OutputStream output = new BufferedOutputStream(Files.newOutputStream(file))) {
			output.write(header(data.capacity()));
			output.write(data.array());
		}
	}

	private static byte[] header(int bytes) {
		return ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
				.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + bytes)
				.put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16).putShort((short) 1).putShort((short) 2)
				.putInt(RATE).putInt(RATE * 4).putShort((short) 4).putShort((short) 16)
				.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(bytes).array();
	}

	private float[][] mixed() {
		float[][] room = echoes();
		float[][] result = new float[2][];

		for (int side = 0; side < 2; side++) {
			result[side] = new float[dry[side].length];

			for (int i = 0; i < result[side].length; i++) {
				result[side][i] = (float) (dry[side][i] + room[side][i] * ROOM);
			}

			Filter.highPass(result[side], RUMBLE);
		}

		return result;
	}

	/** Eight echoes that feed each other, so that nobody hears them one by one. */
	private float[][] echoes() {
		int samples = wet[0].length;
		float[][] result = new float[2][samples];
		double[][] lines = new double[ECHOES.length][];
		double[] gains = new double[ECHOES.length];
		double[] heard = new double[ECHOES.length];
		double[] dull = new double[ECHOES.length];

		for (int line = 0; line < lines.length; line++) {
			lines[line] = new double[ECHOES[line]];
			gains[line] = Math.pow(0.001, ECHOES[line] / (ECHO_SECONDS * RATE));
		}

		for (int i = 0; i < samples; i++) {
			double sum = 0;

			for (int line = 0; line < lines.length; line++) {
				double sample = lines[line][i % ECHOES[line]];
				dull[line] = sample * (1 - DAMPING) + dull[line] * DAMPING;
				heard[line] = dull[line] * gains[line];
				sum += heard[line];
			}

			for (int line = 0; line < lines.length; line++) {
				int side = line % 2;
				lines[line][i % ECHOES[line]] = wet[side][i] + heard[line] - sum * 2 / lines.length;
				result[side][i] += (float) (line < 4 ? heard[line] : -heard[line]);
			}
		}

		return result;
	}
}
