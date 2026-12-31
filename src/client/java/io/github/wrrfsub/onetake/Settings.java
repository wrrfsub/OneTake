package io.github.wrrfsub.onetake;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.HexFormat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

/**
 * @param token what AI apps need to know to connect
 * @param assistant the AI in the chat, or null
 * @param model the model of that AI, or null
 * @param recordAlways whether a replay starts as soon as the player joins a world
 */
record Settings(boolean enabled, int port, String token, String assistant, String model, boolean recordAlways) {
	private static final int DEFAULT_PORT = 47720;
	private static final int TOKEN_BYTES = 24;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	static Settings load(Path file) throws IOException {
		if (!Files.exists(file)) {
			return createDefault();
		}

		Settings settings;

		try {
			settings = GSON.fromJson(Files.readString(file), Settings.class);
		} catch (JsonParseException e) {
			throw new IOException(file + " isn't valid: " + e.getMessage(), e);
		}

		if (settings == null || settings.token == null || settings.token.isBlank() || settings.port < 1 || settings.port > 65_535) {
			throw new IOException(file + " needs enabled, a port from 1 to 65535 and a token. Delete it to get a new one.");
		}

		return settings;
	}

	void save(Path file) throws IOException {
		Files.createDirectories(file.getParent());
		Files.writeString(file, GSON.toJson(this));
	}

	Settings withEnabled(boolean enabled) {
		return new Settings(enabled, port, token, assistant, model, recordAlways);
	}

	Settings withAssistant(String assistant, String model) {
		return new Settings(enabled, port, token, assistant, model, recordAlways);
	}

	Settings withRecordAlways(boolean recordAlways) {
		return new Settings(enabled, port, token, assistant, model, recordAlways);
	}

	private static Settings createDefault() {
		byte[] token = new byte[TOKEN_BYTES];
		new SecureRandom().nextBytes(token);
		return new Settings(false, DEFAULT_PORT, HexFormat.of().formatHex(token), null, null, false);
	}
}
