package io.github.wrrfsub.onetake.chat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** Claude Code, in the mode that is made for other programs. */
final class ClaudeCode extends Assistant {
	private static final String TOOL_PREFIX = "mcp__" + SERVER + "__";
	private static final List<Model> MODELS = List.of(new Model("", "Default"), new Model("fable", "Fable"),
			new Model("opus", "Opus"), new Model("sonnet", "Sonnet"), new Model("haiku", "Haiku"));

	private final String prompt;
	private final ServerStarter server;
	private String session;
	private volatile String model = "";
	private volatile String answering = "";

	ClaudeCode(Path folder, String prompt, ServerStarter server) {
		super("claude", "Claude Code", "claude", folder);
		this.prompt = prompt;
		this.server = server;
	}

	@Override
	public List<Model> models() {
		return MODELS;
	}

	@Override
	public String model() {
		return model;
	}

	@Override
	public String modelName() {
		if (!answering.isEmpty()) {
			return readable(answering);
		}

		return MODELS.stream().filter(candidate -> !model.isEmpty() && candidate.id().equals(model)).map(Model::name).findFirst().orElse("");
	}

	@Override
	public synchronized void useModel(String id) {
		if (!id.equals(model) && MODELS.stream().anyMatch(candidate -> candidate.id().equals(id))) {
			stop();
			model = id;
			answering = "";
		}
	}

	@Override
	public synchronized void startOver() {
		super.startOver();
		session = null;
	}

	@Override
	void ask(String message) throws IOException {
		if (!isRunning()) {
			start();
		}

		JsonObject content = new JsonObject();
		content.addProperty("role", "user");
		content.addProperty("content", message);
		JsonObject event = new JsonObject();
		event.addProperty("type", "user");
		event.add("message", content);
		write(event);
	}

	private void start() throws IOException {
		String program = programPath();
		Server address = server.start();
		Path settings = Files.createTempFile("onetake", ".json");
		Path system = Files.createTempFile("onetake", ".md");
		Files.writeString(settings, new Gson().toJson(Map.of("mcpServers", Map.of(SERVER, Map.of("type", "http",
				"url", address.url(), "headers", Map.of("Authorization", "Bearer " + address.token()))))));
		Files.writeString(system, prompt);

		List<String> command = new ArrayList<>(List.of(program, "--print",
				"--input-format", "stream-json", "--output-format", "stream-json", "--verbose", "--include-partial-messages",
				"--mcp-config", settings.toString(), "--strict-mcp-config", "--allowedTools", "mcp__" + SERVER,
				"--tools", "", "--setting-sources", "", "--disable-slash-commands",
				"--system-prompt-file", system.toString()));

		if (!model.isEmpty()) {
			command.addAll(List.of("--model", model));
		}

		if (session != null) {
			command.addAll(List.of("--resume", session));
		}

		run(new ProcessBuilder(command), settings, system);
	}

	@Override
	void receive(JsonObject event) {
		if (event.has("session_id")) {
			session = event.get("session_id").getAsString();
		}

		switch (text(event, "type")) {
			case "system" -> {
				if (event.has("model")) {
					answering = text(event, "model");
				}
			}
			case "stream_event" -> receiveText(object(event, "event"));
			case "assistant" -> receiveToolCalls(object(event, "message"));
			case "result" -> {
				answered();

				if (event.has("is_error") && event.get("is_error").getAsBoolean()) {
					fail(text(event, "result"));
				}
			}
			default -> {
			}
		}
	}

	private void receiveText(JsonObject event) {
		switch (text(event, "type")) {
			case "content_block_start" -> {
				if (text(object(event, "content_block"), "type").equals("text")) {
					conversation().continueWith("\n\n");
				}
			}
			case "content_block_delta" -> conversation().continueWith(text(object(event, "delta"), "text"));
			default -> {
			}
		}
	}

	private void receiveToolCalls(JsonObject message) {
		if (!message.has("content")) {
			return;
		}

		for (JsonElement element : message.getAsJsonArray("content")) {
			if (element instanceof JsonObject content && text(content, "type").equals("tool_use")) {
				conversation().useTool(text(content, "name").replace(TOOL_PREFIX, ""), text(object(content, "input"), "name"));
			}
		}
	}

	/** Turns claude-opus-5-6 into Opus 5.6, and leaves everything else as it is. */
	static String readable(String id) {
		String plain = id.replaceFirst("\\[.*]$", "").replaceFirst("-\\d{8}$", "");

		if (!plain.matches("claude-[a-z]+(-\\d+)+")) {
			return id;
		}

		String[] parts = plain.split("-", 3);
		return Character.toUpperCase(parts[1].charAt(0)) + parts[1].substring(1) + " " + parts[2].replace('-', '.');
	}
}
