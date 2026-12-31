package io.github.wrrfsub.onetake;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.github.wrrfsub.onetake.chat.Assistant;
import io.github.wrrfsub.onetake.mcp.McpServer;
import io.github.wrrfsub.onetake.mcp.McpTool;

/** The server for AI apps, and whether the player wants it. */
final class Connection {
	private static final Logger LOGGER = LoggerFactory.getLogger("onetake");
	private static final String AUTHORIZATION = "Authorization";
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	private final Path settingsFile = FabricLoader.getInstance().getConfigDir().resolve("onetake.json");
	private final List<McpTool> tools;
	private Settings settings;
	private McpServer server;

	Connection(List<McpTool> tools) {
		this.tools = tools;
	}

	synchronized void startIfEnabled() throws IOException {
		if (settings().enabled()) {
			start();
		}
	}

	/** Starts the server, now and with every start of the game. */
	synchronized void enable() throws IOException {
		start();
		save(settings().withEnabled(true));
	}

	synchronized void disable() throws IOException {
		stop();
		save(settings().withEnabled(false));
	}

	synchronized void stop() {
		if (server != null) {
			server.close();
			server = null;
		}
	}

	synchronized String claudeCommand() {
		return "claude mcp add --scope user --transport http onetake " + server.url()
				+ " --header \"" + AUTHORIZATION + ": Bearer " + settings.token() + "\"";
	}

	/** Starts the server until the game closes, and returns it in the format that most AI apps have in their settings. */
	synchronized String appSettings() throws IOException {
		start();
		Map<String, Object> entry = Map.of("type", "http", "url", server.url(),
				"headers", Map.of(AUTHORIZATION, "Bearer " + settings.token()));
		return GSON.toJson(Map.of("mcpServers", Map.of("onetake", entry)));
	}

	/** Starts the server until the game closes, for the AI in the editor. */
	synchronized Assistant.Server startForChat() throws IOException {
		start();
		return new Assistant.Server(server.url() + "?" + McpServer.CHAT, settings.token());
	}

	/** The AI app outside of the game that used the tools last. */
	synchronized Optional<McpServer.Guest> guest() {
		return server == null ? Optional.empty() : server.guest();
	}

	synchronized Settings settings() throws IOException {
		if (settings == null) {
			settings = Settings.load(settingsFile);
		}

		return settings;
	}

	synchronized void rememberAssistant(String assistant, String model) {
		try {
			save(settings().withAssistant(assistant, model));
		} catch (IOException e) {
			LOGGER.warn("OneTake can't remember the chosen AI", e);
		}
	}

	synchronized boolean recordsAlways() {
		try {
			return settings().recordAlways();
		} catch (IOException e) {
			LOGGER.warn("OneTake can't read its settings", e);
			return false;
		}
	}

	synchronized void toggleRecordAlways() {
		try {
			save(settings().withRecordAlways(!settings().recordAlways()));
		} catch (IOException e) {
			LOGGER.warn("OneTake can't save its settings", e);
		}
	}

	private void start() throws IOException {
		if (server == null) {
			String version = FabricLoader.getInstance().getModContainer("onetake").orElseThrow().getMetadata().getVersion().getFriendlyString();
			server = new McpServer(settings().port(), settings().token(), tools, version, Resources.read("instructions.md"));
		}
	}

	private void save(Settings changed) throws IOException {
		changed.save(settingsFile);
		settings = changed;
	}
}
