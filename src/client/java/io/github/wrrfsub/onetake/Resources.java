package io.github.wrrfsub.onetake;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

public final class Resources {
	private Resources() {
	}

	/** @param path below assets/onetake */
	public static String read(String path) {
		try (InputStream input = Resources.class.getResourceAsStream("/assets/onetake/" + path)) {
			if (input == null) {
				throw new IllegalArgumentException("Missing resource: " + path);
			}

			return new String(input.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
