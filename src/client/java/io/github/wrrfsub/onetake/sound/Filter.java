package io.github.wrrfsub.onetake.sound;

/** Takes high or low parts out of a sound. Changes the samples it gets. */
final class Filter {
	private Filter() {
	}

	/** @return the same samples */
	static float[] lowPass(float[] samples, double hertz) {
		return lowPass(samples, hertz, hertz);
	}

	/** The limit moves from one frequency to another. */
	static float[] lowPass(float[] samples, double from, double to) {
		double low = 0;
		double band = 0;

		for (int i = 0; i < samples.length; i++) {
			double hertz = from * Math.pow(to / from, (double) i / samples.length);
			double g = Math.tan(Math.PI * Math.min(hertz, Mix.RATE * 0.45) / Mix.RATE);
			double step = 1 / (1 + g * (g + Math.sqrt(2)));
			double high = samples[i] - low;
			double newBand = step * (band + g * high);
			double newLow = low + g * newBand;
			band = 2 * newBand - band;
			low = 2 * newLow - low;
			samples[i] = (float) newLow;
		}

		return samples;
	}

	/** @return the same samples */
	static float[] highPass(float[] samples, double hertz) {
		float[] low = lowPass(samples.clone(), hertz);

		for (int i = 0; i < samples.length; i++) {
			samples[i] -= low[i];
		}

		return samples;
	}
}
