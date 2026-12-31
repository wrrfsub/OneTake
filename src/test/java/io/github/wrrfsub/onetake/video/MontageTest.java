package io.github.wrrfsub.onetake.video;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.wrrfsub.onetake.project.Fade;
import io.github.wrrfsub.onetake.project.Look;
import io.github.wrrfsub.onetake.project.Sound;
import io.github.wrrfsub.onetake.project.Text;

/** Needs ffmpeg, like the mod itself. */
class MontageTest {
	@TempDir
	private Path folder;

	@Test
	void cutsClipsMusicAndPictureToOneVideo() throws Exception {
		Library library = new Library(folder);
		Ffmpeg ffmpeg = Ffmpeg.find(library.programs());
		Path red = take(library, ffmpeg, "red");
		Path blue = take(library, ffmpeg, "blue");
		Path logo = library.media().resolve("logo.png");
		Path song = library.media().resolve("song.wav");
		ffmpeg.run(List.of("-f", "lavfi", "-i", "color=white:size=100x50", "-frames:v", "1", logo.toString()));
		ffmpeg.run(List.of("-f", "lavfi", "-i", "sine=duration=1", song.toString()));

		BufferedImage card = Card.draw(Optional.of(ffmpeg.picture(logo)), Text.NONE, 320, 180);
		Montage montage = new Montage(ffmpeg, 320, 180, 30);
		Path video = library.videoFile("trailer");
		double seconds = montage.make(List.of(
				new Clip(red, 1, Fade.NONE, Fade.NONE, Optional.empty(), Text.Style.CLEAN, Look.NONE, Sound.WHOOSH),
				new Clip(blue, 2, Fade.NONE, new Fade(0.5, 0), Optional.of(card), Text.Style.PIXEL, Look.WARM, Sound.HIT)),
				Optional.of(new Montage.Soundtrack(song, 0, 0.5)), video, done -> { });

		assertEquals(3, seconds, 1.0E-9);
		BufferedImage sheet = ImageIO.read(new ByteArrayInputStream(montage.preview(video, 0.5, 3, 2)));
		assertColor("red", 200, 0, 0, sheet, 0, 0);
		assertColor("red", 200, 0, 0, sheet, 1, 0);
		assertColor("blue", 0, 0, 200, sheet, 2, 0);
		assertColor("logo", 200, 200, 200, sheet, 1, 1);

		try (var files = Files.list(video.getParent())) {
			assertEquals(List.of(video), files.toList());
		}
	}

	private static Path take(Library library, Ffmpeg ffmpeg, String color) throws Exception {
		Path take = library.takeFile(color);
		ffmpeg.run(List.of("-f", "lavfi", "-i", "color=" + color + ":size=320x180:rate=30:duration=2",
				"-pix_fmt", "yuv420p", take.toString()));
		return take;
	}

	private static void assertColor(String name, int red, int green, int blue, BufferedImage sheet, int column, int row) {
		int rgb = sheet.getRGB(sheet.getWidth() * (2 * column + 1) / 6, sheet.getHeight() * (2 * row + 1) / 4);
		int[] actual = {rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF};
		int[] expected = {red, green, blue};

		for (int i = 0; i < 3; i++) {
			assertTrue(expected[i] == 0 ? actual[i] < 80 : actual[i] > expected[i], name + " is " + Integer.toHexString(rgb));
		}
	}
}
