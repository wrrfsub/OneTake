package io.github.wrrfsub.onetake.video;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.IntPredicate;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.wrrfsub.onetake.project.Fade;
import io.github.wrrfsub.onetake.project.Look;
import io.github.wrrfsub.onetake.project.Sound;
import io.github.wrrfsub.onetake.project.Text;
import io.github.wrrfsub.onetake.project.Transition;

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
				new Clip(red, 1, Fade.NONE, Fade.NONE, Optional.empty(), Text.NONE, Look.NONE, Sound.WHOOSH, Transition.CUT, Transition.CUT),
				new Clip(blue, 2, Fade.NONE, new Fade(0.5, 0), Optional.of(card), Text.NONE.withStyle(Text.Style.PIXEL), Look.WARM, Sound.HIT, Transition.CUT, Transition.CUT)),
				Optional.of(new Montage.Soundtrack(song, 0, 0.5, 1)), video, done -> { });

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

	@Test
	void showsTheShotBeforeInDissolvesAndTextsOnlyAtTheirTime() throws Exception {
		Library library = new Library(folder);
		Ffmpeg ffmpeg = Ffmpeg.find(library.programs());
		Path red = take(library, ffmpeg, "red");
		Path blue = take(library, ffmpeg, "blue");
		BufferedImage white = new BufferedImage(320, 180, BufferedImage.TYPE_INT_ARGB);
		white.createGraphics().fillRect(0, 0, 320, 180);
		Montage montage = new Montage(ffmpeg, 320, 180, 30);
		Path video = library.videoFile("dissolve");
		montage.make(List.of(
				new Clip(red, 1, Fade.NONE, Fade.NONE, Optional.empty(), Text.NONE, Look.NONE, Sound.NONE, Transition.CUT, Transition.DISSOLVE),
				new Clip(blue, 1, Fade.NONE, Fade.NONE, Optional.empty(), Text.NONE, Look.NONE, Sound.NONE, Transition.DISSOLVE, Transition.ZOOM),
				new Clip(blue, 1, Fade.NONE, Fade.NONE, Optional.of(white), Text.NONE.withStyle(Text.Style.CAPTION).withTimes(0.3, 0.7), Look.NONE, Sound.NONE,
						Transition.ZOOM, Transition.CUT)), Optional.empty(), video, done -> { });

		assertPixel("still mostly red", video, 1.05, rgb -> (rgb >> 16 & 0xFF) > 150 && (rgb & 0xFF) < 100);
		assertPixel("all blue", video, 1.7, rgb -> (rgb >> 16 & 0xFF) < 60 && (rgb & 0xFF) > 200);
		assertPixel("no text yet", video, 2.15, rgb -> (rgb >> 16 & 0xFF) < 60);
		assertPixel("text", video, 2.5, rgb -> (rgb >> 16 & 0xFF) > 200);
		assertPixel("text is gone", video, 2.85, rgb -> (rgb >> 16 & 0xFF) < 60);
	}

	private void assertPixel(String name, Path video, double second, IntPredicate expected) throws Exception {
		Path file = folder.resolve("frame.png");
		Ffmpeg.find(folder).run(List.of("-ss", String.valueOf(second), "-i", video.toString(), "-frames:v", "1", file.toString()));
		int rgb = ImageIO.read(file.toFile()).getRGB(160, 90);
		assertTrue(expected.test(rgb), name + " is " + Integer.toHexString(rgb));
	}

	@Test
	void readsSmallPicturesOfATakeInOrder() throws Exception {
		Library library = new Library(folder);
		Ffmpeg ffmpeg = Ffmpeg.find(library.programs());
		Path take = library.takeFile("both");
		ffmpeg.run(List.of("-f", "lavfi", "-i", "color=red:size=320x180:rate=30:duration=1", "-f", "lavfi", "-i", "color=blue:size=320x180:rate=30:duration=1",
				"-filter_complex", "concat", "-pix_fmt", "yuv420p", take.toString()));
		BufferedImage strip = ffmpeg.strip(take, 2, 4, 32, 18);

		assertEquals(4 * 32, strip.getWidth());
		assertTrue((strip.getRGB(16, 9) >> 16 & 0xFF) > 200);
		assertTrue((strip.getRGB(3 * 32 + 16, 9) & 0xFF) > 200);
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
