package io.github.wrrfsub.onetake.video;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/** Watches a take while it's filmed: finds sudden jumps and dark parts, and keeps a few pictures of it. */
public final class TakeReview {
	private static final int COLUMNS = 32;
	private static final int ROWS = 18;
	private static final double DARK = 8;
	private static final double JUMP_FACTOR = 4;
	private static final double JUMP_MARGIN = 3;

	private final int width;
	private final int height;
	private final int fps;
	private final Set<Integer> pictureFrames = new TreeSet<>();
	private final List<BufferedImage> pictures = new ArrayList<>();
	private final List<Double> changes = new ArrayList<>();
	private final List<Integer> darkFrames = new ArrayList<>();
	private double[] previous;
	private int frame;

	public TakeReview(int width, int height, int fps, int frames, int pictures) {
		this.width = width;
		this.height = height;
		this.fps = fps;

		for (int i = 0; i < pictures; i++) {
			pictureFrames.add((int) Math.round((double) i * (frames - 1) / Math.max(1, pictures - 1)));
		}
	}

	/** @param pixels RGBA, read without moving the position of the buffer */
	void add(ByteBuffer pixels) {
		double[] brightness = brightness(pixels);

		if (Arrays.stream(brightness).average().orElseThrow() < DARK) {
			darkFrames.add(frame);
		}

		if (previous != null) {
			changes.add(difference(previous, brightness));
		}

		if (pictureFrames.contains(frame)) {
			pictures.add(ContactSheet.shrink(pixels, width, height));
		}

		previous = brightness;
		frame++;
	}

	public List<BufferedImage> pictures() {
		return pictures;
	}

	/** Problems in plain words, empty if the take looks fine. */
	public List<String> problems() {
		List<String> problems = new ArrayList<>();
		List<Integer> jumps = jumps();

		if (!jumps.isEmpty()) {
			problems.add("The picture jumps at " + times(jumps) + ". Something passes right in front of the camera, "
					+ "or part of the world appeared late.");
		}

		if (!darkFrames.isEmpty()) {
			problems.add("The picture is almost black at " + times(darkFrames) + ".");
		}

		return problems;
	}

	private List<Integer> jumps() {
		if (changes.isEmpty()) {
			return List.of();
		}

		double median = changes.stream().sorted().skip(changes.size() / 2).findFirst().orElseThrow();
		List<Integer> jumps = new ArrayList<>();

		for (int i = 0; i < changes.size(); i++) {
			if (changes.get(i) > median * JUMP_FACTOR + JUMP_MARGIN) {
				jumps.add(i + 1);
			}
		}

		return jumps;
	}

	private String times(List<Integer> frames) {
		List<String> ranges = new ArrayList<>();

		for (int i = 0; i < frames.size(); i++) {
			int from = frames.get(i);

			while (i + 1 < frames.size() && frames.get(i + 1) == frames.get(i) + 1) {
				i++;
			}

			int to = frames.get(i);
			ranges.add(from == to ? seconds(from) : seconds(from) + " to " + seconds(to));
		}

		return String.join(", ", ranges);
	}

	private String seconds(int frame) {
		return String.format(Locale.ROOT, "%.2f s", (double) frame / fps);
	}

	private double[] brightness(ByteBuffer pixels) {
		double[] cells = new double[COLUMNS * ROWS];
		int[] samples = new int[cells.length];
		int step = Math.max(1, height / (ROWS * 8));

		for (int y = 0; y < height; y += step) {
			for (int x = 0; x < width; x += step) {
				int cell = y * ROWS / height * COLUMNS + x * COLUMNS / width;
				int index = (y * width + x) * 4;
				cells[cell] += 0.2126 * (pixels.get(index) & 0xFF)
						+ 0.7152 * (pixels.get(index + 1) & 0xFF)
						+ 0.0722 * (pixels.get(index + 2) & 0xFF);
				samples[cell]++;
			}
		}

		for (int i = 0; i < cells.length; i++) {
			cells[i] /= Math.max(1, samples[i]);
		}

		return cells;
	}

	private static double difference(double[] a, double[] b) {
		double sum = 0;

		for (int i = 0; i < a.length; i++) {
			sum += Math.abs(a[i] - b[i]);
		}

		return sum / a.length;
	}
}
