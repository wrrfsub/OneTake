package io.github.wrrfsub.onetake;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import io.github.wrrfsub.onetake.mcp.McpServer;
import io.github.wrrfsub.onetake.tool.Tools;
import io.github.wrrfsub.onetake.video.Library;

/** The server for AI apps, and whether the player wants it. */
final class Connection {
	private static final String AUTHORIZATION = "Authorization";
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	private final Path settingsFile = FabricLoader.getInstance().getConfigDir().resolve("onetake.json");
	private final Path folder = FabricLoader.getInstance().getGameDir().resolve("onetake");
	private McpServer server;
	private String token;

	void startIfEnabled() throws IOException {
		Settings settings = Settings.load(settingsFile);

		if (settings.enabled()) {
			start(settings);
		}
	}

	/** Starts the server, now and with every start of the game. */
	void enable() throws IOException {
		Settings settings = Settings.load(settingsFile).withEnabled(true);
		start(settings);
		settings.save(settingsFile);
	}

	void disable() throws IOException {
		stop();
		Settings.load(settingsFile).withEnabled(false).save(settingsFile);
	}

	void stop() {
		if (server != null) {
			server.close();
			server = null;
		}
	}

	String claudeCommand() {
		return "claude mcp add --scope user --transport http onetake " + server.url()
				+ " --header \"" + AUTHORIZATION + ": Bearer " + token + "\"";
	}

	/** The server in the format that most AI apps have in their settings file. */
	String appSettings() {
		Map<String, Object> entry = Map.of("type", "http", "url", server.url(), "headers", Map.of(AUTHORIZATION, "Bearer " + token));
		return GSON.toJson(Map.of("mcpServers", Map.of("onetake", entry)));
	}

	private void start(Settings settings) throws IOException {
		if (server != null) {
			return;
		}

		String version = FabricLoader.getInstance().getModContainer("onetake").orElseThrow().getMetadata().getVersion().getFriendlyString();
		server = new McpServer(settings.port(), settings.token(), Tools.create(new Library(folder)), version, Resources.read("instructions.md"));
		token = settings.token();
	}
}
