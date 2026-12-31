package io.github.wrrfsub.onetake.sound;

import java.util.Random;

import io.github.wrrfsub.onetake.project.Sound;

/** Puts the sounds of cuts into a mix. */
public final class Stinger {
	private static final double RISER_SECONDS = 2;

	private Stinger() {
	}

	/** @param cut when the shot starts, in seconds. Some sounds begin before it */
	public static void add(Mix mix, Sound sound, double cut) {
		Instruments instruments = new Instruments(new Random(1));

		switch (sound) {
			case WHOOSH -> mix.add(instruments.whoosh(), cut - 0.4, 0.5, 0, 0.3);
			case HIT -> mix.add(instruments.hit(), cut, 0.8, 0, 0.35);
			case BOOM -> mix.add(instruments.boom(), cut, 0.8, 0, 0.4);
			case RISER -> mix.add(instruments.swell(RISER_SECONDS), cut - RISER_SECONDS, 0.45, 0, 0.4);
			case SHUTTER -> mix.add(instruments.shutter(), cut, 0.6, 0, 0.1);
			case NONE -> { }
		}
	}
}
