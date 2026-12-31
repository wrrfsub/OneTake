package io.github.wrrfsub.onetake.tool;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.OptionalDouble;

import com.mojang.blaze3d.platform.NativeImage;

import io.github.wrrfsub.onetake.camera.CameraPose;
import io.github.wrrfsub.onetake.studio.Frame;
import io.github.wrrfsub.onetake.studio.Shoot;
import io.github.wrrfsub.onetake.video.ContactSheet;

/** Takes small pictures of the world. */
final class Snapshots {
	private static final int WIDTH = 1280;
	private static final int HEIGHT = 720;
	private static final int FPS = 60;

	private Snapshots() {
	}

	/** @param warmUp frames drawn before each picture, so the game notices what it has to load */
	static List<BufferedImage> take(List<CameraPose> poses, OptionalDouble time, boolean showPlayer, boolean clearWeather, int warmUp)
			throws Exception {
		List<Frame> frames = new ArrayList<>();

		for (CameraPose pose : poses) {
			frames.addAll(Collections.nCopies(warmUp, new Frame(pose, time, false)));
			frames.add(new Frame(pose, time, true));
		}

		List<BufferedImage> pictures = Collections.synchronizedList(new ArrayList<>());
		Game.film(new Shoot(WIDTH, HEIGHT, FPS, showPlayer, clearWeather, frames, image -> pictures.add(shrink(image))));
		return pictures;
	}

	private static BufferedImage shrink(NativeImage image) {
		try (image) {
			return ContactSheet.shrink(image.getPixelBytes(), image.getWidth(), image.getHeight());
		}
	}
}
