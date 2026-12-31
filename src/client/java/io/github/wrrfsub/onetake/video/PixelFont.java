package io.github.wrrfsub.onetake.video;

import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;

import javax.imageio.ImageIO;

/** The letters of the game, taken from the game itself. */
final class PixelFont {
	/** How many pixels a capital letter is high. */
	static final int CAPITAL = 7;

	private static final int CELL = 8;
	private static final int COLUMNS = 16;
	private static final int SPACE = 4;
	private static final int VISIBLE = 0x40;
	private static BufferedImage letters;

	private PixelFont() {
	}

	static boolean canWrite(String text) {
		return text.chars().allMatch(letter -> letter >= ' ' && letter <= '~');
	}

	/** @param pixel how big one pixel becomes */
	static Shape write(String text, double pixel) throws IOException {
		BufferedImage font = letters();
		Area shape = new Area();
		int left = 0;

		for (char letter : text.toCharArray()) {
			int end = 0;

			for (int y = 0; y < CELL; y++) {
				for (int x = 0; x < CELL; x++) {
					if ((font.getRGB(letter % COLUMNS * CELL + x, letter / COLUMNS * CELL + y) >>> 24) > VISIBLE) {
						shape.add(new Area(new Rectangle(left + x, y, 1, 1)));
						end = Math.max(end, x + 1);
					}
				}
			}

			left += end == 0 ? SPACE : end + 1;
		}

		return shape.createTransformedArea(AffineTransform.getScaleInstance(pixel, pixel));
	}

	private static synchronized BufferedImage letters() throws IOException {
		if (letters == null) {
			try (InputStream input = PixelFont.class.getResourceAsStream("/assets/minecraft/textures/font/ascii.png")) {
				if (input == null) {
					throw new IOException("The game has no letters");
				}

				letters = ImageIO.read(input);
			}
		}

		return letters;
	}
}
