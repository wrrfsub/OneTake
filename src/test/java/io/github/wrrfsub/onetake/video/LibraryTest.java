package io.github.wrrfsub.onetake.video;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.wrrfsub.onetake.camera.Easing;
import io.github.wrrfsub.onetake.camera.Keyframe;
import io.github.wrrfsub.onetake.project.Key;
import io.github.wrrfsub.onetake.project.Shot;
import io.github.wrrfsub.onetake.project.VideoSize;
import io.github.wrrfsub.onetake.project.Weather;

class LibraryTest {
	@TempDir
	private Path folder;
	private Library library;

	@BeforeEach
	void open() throws IOException {
		library = new Library(folder.resolve("onetake"));
	}

	@Test
	void remembersTakesThatHaveAVideo() throws IOException {
		Take kept = new Take(shot("castle"), VideoSize.FULL_HD, 241);
		library.save(kept);
		library.save(new Take(shot("lost"), VideoSize.FULL_HD, 241));
		Files.createFile(library.takeFile("castle"));

		assertEquals(kept, library.take("castle").orElseThrow());
		assertTrue(library.take("lost").isEmpty());
	}

	@Test
	void knowsWhetherATakeIsUpToDate() {
		Take take = new Take(shot("castle"), VideoSize.FULL_HD, 241);

		assertTrue(take.shows(shot("castle").withPicture("logo.png"), VideoSize.FULL_HD));
		assertFalse(take.shows(shot("castle").lasting(5), VideoSize.FULL_HD));
		assertFalse(take.shows(shot("castle"), new VideoSize(1080, 1920, 60, false)));
	}

	private static Shot shot(String name) {
		Keyframe view = new Keyframe(new Vec3(0.1, 70, 0), new Vec3(5, 65, 3.3), 60);
		return new Shot(name, 4, List.of(new Key(0, view)), Easing.NONE, 6000.0, null, Weather.CLEAR, false, null, null);
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "../escape", "a/b", "a\\b", "UPPER", "dot.dot", "0123456789012345678901234567890123456789x"})
	void refusesNamesThatCouldLeaveTheFolder(String name) {
		assertFalse(Library.isValidName(name));
		assertThrows(IllegalArgumentException.class, () -> library.takeFile(name));
		assertThrows(IllegalArgumentException.class, () -> library.videoFile(name));
	}

	@Test
	void onlyFindsMediaInItsFolder() throws IOException {
		Files.createFile(library.media().resolve("song.mp3"));
		Files.createFile(folder.resolve("private.txt"));

		assertEquals(List.of("song.mp3"), library.allMedia());
		assertTrue(library.mediaFile("song.mp3").isPresent());
		assertTrue(library.mediaFile("../../private.txt").isEmpty());
	}
}
