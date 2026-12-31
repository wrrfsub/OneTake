package io.github.wrrfsub.onetake.video;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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
		Take kept = new Take("castle", 1920, 1080, 60, 300);
		library.save(kept);
		library.save(new Take("lost", 1920, 1080, 60, 300));
		Files.createFile(library.takeFile("castle"));

		assertEquals(List.of(kept), library.allTakes());
		assertTrue(library.take("lost").isEmpty());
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
