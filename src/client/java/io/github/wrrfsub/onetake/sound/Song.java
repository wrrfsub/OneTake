package io.github.wrrfsub.onetake.sound;

import java.util.List;
import java.util.stream.Stream;

/**
 * What a piece of music should be like. Bars have four beats.
 *
 * @param seed another number makes another tune
 */
public record Song(Mood mood, double beatsPerMinute, List<Part> parts, long seed) {
	/** Also decides which chords and instruments are used. */
	public enum Mood {
		EPIC(90), CALM(80), HAPPY(112), DARK(84), HYPE(140);

		private final double beatsPerMinute;

		Mood(double beatsPerMinute) {
			this.beatsPerMinute = beatsPerMinute;
		}

		public double usualSpeed() {
			return beatsPerMinute;
		}
	}

	public enum Kind {
		INTRO, BUILD, DROP, BREAK, END
	}

	public record Part(Kind kind, int bars) {
	}

	public Song {
		parts = List.copyOf(parts);
	}

	/** Music that starts quietly, has its loudest part in the middle and stops exactly at the end of a video. */
	public static Song lasting(double seconds, Mood mood, long seed) {
		int bars = Math.max(2, (int) Math.round(seconds * mood.usualSpeed() / 240));
		int end = bars < 8 ? 1 : 2;
		int intro = bars / 6;
		int build = bars / 8;
		int rest = bars - end - intro - build;
		int pause = rest < 12 ? 0 : 2;
		int second = pause == 0 ? 0 : (rest - pause) / 2;
		List<Part> parts = Stream.of(new Part(Kind.INTRO, intro), new Part(Kind.BUILD, build), new Part(Kind.DROP, rest - pause - second),
				new Part(Kind.BREAK, pause), new Part(Kind.DROP, second), new Part(Kind.END, end)).filter(part -> part.bars() > 0).toList();
		return new Song(mood, bars * 240 / seconds, parts, seed);
	}

	public double beat() {
		return 60 / beatsPerMinute;
	}

	public double bar() {
		return 4 * beat();
	}

	public int bars() {
		return parts.stream().mapToInt(Part::bars).sum();
	}

	public double seconds() {
		return bars() * bar();
	}
}
