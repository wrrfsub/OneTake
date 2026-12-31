package io.github.wrrfsub.onetake.sound;

import java.util.Random;

import io.github.wrrfsub.onetake.sound.Song.Kind;
import io.github.wrrfsub.onetake.sound.Song.Mood;
import io.github.wrrfsub.onetake.sound.Song.Part;

/** Writes music for videos: chords, a tune that comes back, a bass and drums. */
public final class Composer {
	private static final int[] MAJOR = {0, 2, 4, 5, 7, 9, 11};
	private static final int[] MINOR = {0, 2, 3, 5, 7, 8, 10};
	private static final int LOWEST_CHORD_NOTE = 60;
	private static final int LOWEST_BASS_NOTE = 31;
	/** The lengths of the notes in a bar of the tune, in beats. */
	private static final double[][] RHYTHMS = {
			{1.5, 0.5, 2}, {1, 1, 1, 1}, {1.5, 0.5, 1, 1}, {2, 1, 1}, {0.5, 0.5, 1, 2}, {1, 0.5, 0.5, 2}};
	private static final int[][] SHAPES = {{0, 1, 2, 1}, {0, 2, 1, 0}, {2, 1, 0, 1}, {0, -1, 0, 2}, {4, 2, 1, 0}, {0, 1, 0, -1}};
	private static final int[] ARPEGGIO = {0, 2, 3, 1, 2, 0, 3, 2, 1, 3, 2, 0, 3, 1, 2, 3};

	private final Song song;
	private final Mix mix;
	private final Instruments play;
	private final Random random;
	private final int[] scale;
	private final int key;
	private final int[] chords;
	private final double[] rhythm;
	private final int[] shape;

	private Composer(Song song, double tail) {
		this.song = song;
		this.mix = new Mix(song.seconds() + tail);
		this.random = new Random(song.seed());
		this.play = new Instruments(random);
		this.scale = song.mood() == Mood.CALM || song.mood() == Mood.HAPPY ? MAJOR : MINOR;
		this.key = random.nextInt(-4, 4);
		this.chords = chords(song.mood(), random.nextInt(2));
		this.rhythm = RHYTHMS[random.nextInt(RHYTHMS.length)];
		this.shape = SHAPES[random.nextInt(SHAPES.length)];
	}

	/** @return the finished music, as long as the song */
	public static Mix compose(Song song) {
		Composer composer = new Composer(song, 0);
		composer.play();
		return composer.mix;
	}

	/** Steps of the scale the chords start on. */
	private static int[] chords(Mood mood, int variant) {
		return switch (mood) {
			case EPIC -> variant == 0 ? new int[] {0, 5, 2, 6} : new int[] {0, 5, 3, 4};
			case CALM -> variant == 0 ? new int[] {0, 4, 5, 3} : new int[] {0, 5, 3, 4};
			case HAPPY -> variant == 0 ? new int[] {0, 3, 4, 3} : new int[] {0, 4, 5, 3};
			case DARK -> variant == 0 ? new int[] {0, 0, 5, 4} : new int[] {0, 5, 0, 6};
			case HYPE -> variant == 0 ? new int[] {0, 0, 5, 6} : new int[] {0, 5, 6, 0};
		};
	}

	private void play() {
		int bar = 0;
		int drops = 0;

		for (int i = 0; i < song.parts().size(); i++) {
			Part part = song.parts().get(i);
			double start = bar * song.bar();
			boolean arrives = part.kind() == Kind.DROP || part.kind() == Kind.END;

			if (arrives) {
				mix.add(play.boom(), start, bar == 0 ? 0.4 : 0.6, 0, 0.35);
			}

			for (int j = 0; j < part.bars(); j++) {
				playBar(part, j, bar++, drops);
			}

			drops += part.kind() == Kind.DROP ? 1 : 0;
			boolean leadsUp = i + 1 < song.parts().size() && song.parts().get(i + 1).kind() == Kind.DROP;

			if (leadsUp) {
				double end = bar * song.bar();
				double length = Math.min(part.bars(), 2) * song.bar();
				mix.add(play.swell(length), end - length, 0.12, 0, 0.6);
				mix.duck(end - song.beat() / 3, end - 0.01, 0.12);
			}
		}
	}

	private void playBar(Part part, int barOfPart, int bar, int drops) {
		double start = bar * song.bar();
		int root = chords[bar % chords.length];
		double progress = (double) barOfPart / part.bars();
		boolean last = part.kind() == Kind.END && barOfPart > 0;

		if (last) {
			return;
		}

		double chordLength = part.kind() == Kind.END ? part.bars() * song.bar() : song.bar() + 1.2;
		double brightness = switch (part.kind()) {
			case INTRO -> 800 + 900 * progress;
			case BUILD -> 1100 + 2600 * progress;
			case DROP -> 3200;
			case BREAK, END -> 1500;
		};
		double pad = part.kind() == Kind.DROP ? 0.16 : part.kind() == Kind.BUILD ? 0.12 : 0.09;
		int[] notes = {bassNote(root) + 24, chordNote(root, 0), chordNote(root, 1), chordNote(root, 2)};
		double end = part.kind() == Kind.BUILD ? brightness + 2600.0 / part.bars() : brightness;
		mix.add(play.pad(notes, chordLength, brightness, end), start, pad, -0.7, 0.5);
		mix.add(play.pad(notes, chordLength, brightness, end), start, pad, 0.7, 0.5);

		switch (part.kind()) {
			case INTRO, BREAK -> playQuiet(root, start, bar, part.kind() == Kind.BREAK, barOfPart);
			case BUILD -> playBuild(root, start, progress, part.bars());
			case DROP -> playDrop(root, start, bar, barOfPart, part.bars(), drops);
			case END -> playEnd(root, start);
		}
	}

	private void playQuiet(int root, double start, int bar, boolean hasTune, int barOfPart) {
		double beat = song.beat();

		if (song.mood() == Mood.HYPE) {
			playTune(root, start, bar, 0, (note, at, length) -> mix.add(play.cowbell(note), at, 0.05, 0.1, 0.7));
		} else if (hasTune) {
			playTune(root, start, bar, 0, (note, at, length) -> mix.add(play.piano(note, 0.75, 3.5), at, 0.13, 0.1, 0.6));
		} else {
			int[] order = {0, 2, 3, 1};

			for (int k = 0; k < 4; k++) {
				double late = Math.max(0, random.nextGaussian() * 0.005);
				mix.add(play.piano(chordNote(root, order[k]) + (k == 2 ? 12 : 0), 0.62, 4), start + k * beat + late, 0.13, (order[k] - 1.5) * 0.25, 0.6);
			}
		}

		if (barOfPart > 0) {
			mix.add(play.bass(bassNote(root) + 12, song.bar() - 0.05), start, 0.12, 0, 0.05);
		}
	}

	private void playBuild(int root, double start, double progress, int bars) {
		double beat = song.beat();
		boolean fast = progress + 1.0 / bars > 0.99;
		int rolls = fast ? 16 : 8;

		for (int k = 0; k < rolls; k++) {
			double loudness = 0.05 + 0.14 * (progress + (double) k / rolls / bars);
			float[] drum = song.mood() == Mood.EPIC ? play.drum() : song.mood() == Mood.CALM ? play.shaker() : play.snare();
			mix.add(drum, start + k * song.bar() / rolls, loudness, 0, 0.3);
		}

		for (int k = 0; k < 8; k++) {
			mix.add(play.pluck(chordNote(root, k % 4) + 12), start + k * beat / 2, 0.045, k % 2 == 0 ? 0.4 : -0.4, 0.6);
		}

		mix.add(play.bass(bassNote(root) + 12, song.bar() - 0.05), start, 0.16, 0, 0.05);
	}

	private void playDrop(int root, double start, int bar, int barOfPart, int bars, int drops) {
		boolean fill = barOfPart % 4 == 3 || barOfPart == bars - 1;
		playDrums(start, fill);
		playBass(root, start);
		int octave = drops > 0 || barOfPart >= 8 ? 12 : 0;

		if (song.mood() != Mood.HYPE) {
			int steps = song.mood() == Mood.CALM || song.mood() == Mood.DARK ? 8 : 16;

			for (int k = 0; k < steps; k++) {
				double volume = song.mood() == Mood.CALM ? 0.05 : 0.065;
				mix.add(play.pluck(chordNote(root, ARPEGGIO[k]) + (k % 3 == 0 ? 0 : 12)), start + k * song.bar() / steps, volume, k % 2 == 0 ? 0.45 : -0.45, 0.6);
			}
		}

		playTune(root, start, bar, octave, (note, at, length) -> {
			switch (song.mood()) {
				case HYPE -> mix.add(play.cowbell(note + 12), at, 0.17, 0.05, 0.35);
				case CALM -> mix.add(play.piano(note, 0.8, 3), at, 0.18, 0.1, 0.6);
				default -> {
					mix.add(play.lead(note, length - 0.04), at, 0.05, 0, 0.7);
					mix.add(play.piano(note, 0.8, 3), at, 0.18, 0.1, 0.6);
				}
			}
		});
	}

	private void playDrums(double start, boolean fill) {
		double beat = song.beat();
		double[] kicks = switch (song.mood()) {
			case HAPPY -> new double[] {0, 1, 2, 3};
			case EPIC -> new double[] {0, 1.5, 2, 3.5};
			case HYPE -> new double[] {0, 1.5, 2.5, 3.75};
			case DARK -> new double[] {0, 2.5};
			case CALM -> new double[] {0, 2};
		};

		for (double kick : kicks) {
			mix.add(play.kick(), start + kick * beat, song.mood() == Mood.CALM ? 0.25 : 0.48, 0, 0.1);

			if (song.mood() == Mood.EPIC) {
				mix.add(play.drum(), start + kick * beat, 0.24, kick % 1 == 0 ? -0.2 : 0.3, 0.45);
			}
		}

		switch (song.mood()) {
			case HYPE, DARK -> mix.add(play.clap(), start + 2 * beat, 0.24, 0, 0.3);
			case CALM -> { }
			default -> {
				mix.add(play.snare(), start + beat, 0.24, 0.05, 0.35);
				mix.add(play.snare(), start + 3 * beat, 0.24, 0.05, 0.35);
			}
		}

		int steps = song.mood() == Mood.CALM ? 8 : 16;

		for (int k = 0; k < steps; k++) {
			double at = start + k * song.bar() / steps;

			if (song.mood() == Mood.CALM) {
				mix.add(play.shaker(), at, k % 2 == 0 ? 0.03 : 0.05, 0.3, 0.15);
			} else {
				mix.add(play.hat(false), at, k % 4 == 0 ? 0.045 : 0.028, -0.3, 0.1);
			}
		}

		for (int k = 0; k < 4 && song.mood() == Mood.HAPPY; k++) {
			mix.add(play.hat(true), start + (k + 0.5) * beat, 0.05, 0.3, 0.1);
		}

		for (int k = 1; k < 4 && fill && song.mood() != Mood.CALM; k++) {
			mix.add(song.mood() == Mood.EPIC ? play.drum() : play.snare(), start + (3 + k * 0.25) * beat, 0.12 + 0.05 * k, 0.1 * k, 0.35);
		}
	}

	private void playBass(int root, double start) {
		double beat = song.beat();
		int note = bassNote(root);
		double[][] hits = song.mood() == Mood.CALM ? new double[][] {{0, 4}}
				: song.mood() == Mood.HYPE ? new double[][] {{0, 1.4}, {1.5, 0.9}, {2.5, 1.2}, {3.75, 0.25}}
				: new double[][] {{0, 1.5}, {1.5, 1}, {2.5, 1.5}};

		for (double[] hit : hits) {
			double seconds = hit[1] * beat - 0.02;
			mix.add(song.mood() == Mood.HYPE ? play.hardBass(note, seconds) : play.bass(note, seconds), start + hit[0] * beat, 0.18, 0, 0.03);
		}
	}

	private void playEnd(int root, double start) {
		double[] times = {0, 0.02, 0.04, 0.06};

		for (int k = 0; k < 4; k++) {
			mix.add(play.piano(chordNote(root, k) + (k == 3 ? 12 : 0), 0.8, 5), start + times[k], 0.16, (k - 1.5) * 0.25, 0.7);
		}

		mix.add(play.piano(bassNote(root) + 12, 0.7, 6), start, 0.2, 0, 0.4);
		mix.add(play.bass(bassNote(root) + 12, song.bar()), start, 0.16, 0, 0.05);
	}

	private interface Voice {
		void play(int note, double at, double seconds);
	}

	/** The same short idea in each bar, moved to the chord. Every fourth bar rests on one note. */
	private void playTune(int root, double start, int bar, int octave, Voice voice) {
		if (bar % 4 == 3) {
			voice.play(tuneNote(root, 2) + octave, start, 3 * song.beat());
			return;
		}

		double at = 0;

		for (int k = 0; k < rhythm.length; k++) {
			int step = k == 0 && bar % 2 == 1 ? shape[0] + 2 : shape[k];
			voice.play(tuneNote(root, step) + octave, start + at * song.beat(), rhythm[k] * song.beat());
			at += rhythm[k];
		}
	}

	private int tuneNote(int root, int step) {
		int note = note(root + step + 7);
		return note < LOWEST_CHORD_NOTE + 6 ? note + 12 : note > LOWEST_CHORD_NOTE + 21 ? note - 12 : note;
	}

	/** @param index 0 to 2 for the notes of the chord from low to high, 3 for the first one again, higher */
	private int chordNote(int root, int index) {
		int note = note(root + 2 * (index % 3));

		while (note < LOWEST_CHORD_NOTE) {
			note += 12;
		}

		return index == 3 ? note + 12 : note;
	}

	private int bassNote(int root) {
		int note = note(root) - 24;

		while (note < LOWEST_BASS_NOTE) {
			note += 12;
		}

		while (note >= LOWEST_BASS_NOTE + 12) {
			note -= 12;
		}

		return note;
	}

	/** @param step on the scale, 0 is the note of the key */
	private int note(int step) {
		return 60 + key + 12 * Math.floorDiv(step, scale.length) + scale[Math.floorMod(step, scale.length)];
	}
}
