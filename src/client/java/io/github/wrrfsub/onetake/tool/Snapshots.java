package io.github.wrrfsub.onetake.tool;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.OptionalDouble;

import com.mojang.blaze3d.platform.NativeImage;

import io.github.wrrfsub.onetake.camera.CameraPose;
import io.github.wrrfsub.onetake.project.Weather;
import io.github.wrrfsub.onetake.studio.Frame;
import io.github.wrrfsub.onetake.studio.Shoot;
import io.github.wrrfsub.onetake.studio.Studio;
import io.github.wrrfsub.onetake.video.ContactSheet;

/** Takes small pictures of the world. */
record Snapshots(List<BufferedImage> pictures, boolean terrainMissing) {
	private static final int WIDTH = 1280;
	private static final int HEIGHT = 720;
	private static final int FPS = 60;

	/**
	 * @param moments for each pose, where in the replay the picture is taken, in seconds, or empty for the current moment
	 * @param warmUp frames drawn before each picture, so the game notices what it has to load
	 */
	static Snapshots take(List<CameraPose> poses, List<Double> moments, OptionalDouble time, boolean showPlayer, Weather weather, int warmUp)
			throws Exception {
		if (moments.isEmpty()) {
			return take(poses, (Double) null, time, showPlayer, weather, warmUp);
		}

		List<BufferedImage> pictures = new ArrayList<>();
		boolean terrainMissing = false;

		for (int i = 0; i < poses.size(); i++) {
			Snapshots snapshot = take(List.of(poses.get(i)), moments.get(i), time, showPlayer, weather, warmUp);
			pictures.addAll(snapshot.pictures());
			terrainMissing |= snapshot.terrainMissing();
		}

		return new Snapshots(pictures, terrainMissing);
	}

	private static Snapshots take(List<CameraPose> poses, Double moment, OptionalDouble time, boolean showPlayer, Weather weather, int warmUp)
			throws Exception {
		List<Frame> frames = new ArrayList<>();

		for (CameraPose pose : poses) {
			frames.addAll(Collections.nCopies(warmUp, new Frame(pose, time, 0, 0, 1.0 / FPS, false)));
			frames.add(new Frame(pose, time, 0, 0, 1.0 / FPS, true));
		}

		List<BufferedImage> pictures = Collections.synchronizedList(new ArrayList<>());
		Studio.Report report = Game.film(new Shoot(WIDTH, HEIGHT, FPS, showPlayer, weather, List.of(), List.of(), moment, frames,
				image -> pictures.add(shrink(image))));
		return new Snapshots(pictures, report.terrainMissing());
	}

	private static BufferedImage shrink(NativeImage image) {
		try (image) {
			return ContactSheet.shrink(image.getPixelBytes(), image.getWidth(), image.getHeight());
		}
	}
}
