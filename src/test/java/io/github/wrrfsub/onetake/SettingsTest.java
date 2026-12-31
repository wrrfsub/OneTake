package io.github.wrrfsub.onetake;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SettingsTest {
	@TempDir
	private Path folder;

	@Test
	void isOffWithItsOwnTokenAtFirst() throws IOException {
		Settings first = Settings.load(folder.resolve("missing.json"));
		Settings second = Settings.load(folder.resolve("missing.json"));

		assertFalse(first.enabled());
		assertEquals(48, first.token().length());
		assertNotEquals(first.token(), second.token());
	}

	@Test
	void keepsWhatWasSaved() throws IOException {
		Path file = folder.resolve("config/onetake.json");
		Settings settings = Settings.load(file).withEnabled(true);
		settings.save(file);

		assertEquals(settings, Settings.load(file));
	}

	@Test
	void refusesToRunWithoutToken() throws IOException {
		Path file = Files.writeString(folder.resolve("onetake.json"), "{\"enabled\": true, \"port\": 47720}");

		assertThrows(IOException.class, () -> Settings.load(file));
	}
}
