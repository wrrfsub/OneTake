package io.github.wrrfsub.onetake.chat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** An AI program that speaks the Agent Client Protocol, see agentclientprotocol.com. */
final class AcpAgent extends Assistant {
	private static final int PROTOCOL_VERSION = 1;
	private static final int METHOD_NOT_FOUND = -32601;
	private static final Set<String> DANGEROUS = Set.of("edit", "delete", "move", "execute");

	@FunctionalInterface
	private interface Answer {
		void accept(JsonObject result) throws IOException;
	}

	private final List<String> arguments;
	private final Map<String, String> environment;
	private final Path folder;
	private final String prompt;
	private final ServerStarter server;
	private final Map<Integer, Answer> waiting = new HashMap<>();
	private final Set<String> seenTools = new HashSet<>();
	private int lastId;
	private String session;
	private String unsent;
	private boolean knowsPrompt;
	private volatile List<Model> models = List.of();
	private volatile String wanted = "";
	private volatile String model = "";

	AcpAgent(String id, String name, String program, List<String> arguments, Map<String, String> environment,
			Path folder, String prompt, ServerStarter server) {
		super(id, name, program, folder);
		this.arguments = arguments;
		this.environment = environment;
		this.folder = folder;
		this.prompt = prompt;
		this.server = server;
	}

	@Override
	public List<Model> models() {
		return models;
	}

	@Override
	public String model() {
		return model.isEmpty() ? wanted : model;
	}

	@Override
	public String modelName() {
		String current = model();
		return models.stream().filter(candidate -> candidate.id().equals(current)).map(Model::name).findFirst().orElse(current);
	}

	@Override
	public synchronized void useModel(String id) {
		wanted = id;

		try {
			chooseWantedModel();
		} catch (IOException e) {
			fail(e.getMessage());
		}
	}

	@Override
	public synchronized void prepare() {
		if (isRunning() || !isInstalled()) {
			return;
		}

		try {
			start();
		} catch (IOException e) {
			fail(e.getMessage());
		}
	}

	@Override
	public synchronized void stop() {
		if (isBusy() && session != null) {
			JsonObject params = new JsonObject();
			params.addProperty("sessionId", session);

			try {
				write(message("session/cancel", params));
				answered();
				return;
			} catch (IOException e) {
				// The program is gone already, so there is nothing to cancel.
			}
		}

		super.stop();
	}

	@Override
	public synchronized void startOver() {
		super.startOver();
		endProcess();
	}

	@Override
	void ended() {
		waiting.clear();
		session = null;
		unsent = null;
		knowsPrompt = false;
	}

	@Override
	void ask(String message) throws IOException {
		if (!isRunning()) {
			start();
		}

		if (session == null) {
			unsent = message;
		} else {
			sendPrompt(message);
		}
	}

	private void start() throws IOException {
		List<String> command = new ArrayList<>();
		command.add(programPath());
		command.addAll(arguments);
		ProcessBuilder builder = new ProcessBuilder(command);
		builder.environment().putAll(environment);
		run(builder);

		JsonObject files = new JsonObject();
		files.addProperty("readTextFile", false);
		files.addProperty("writeTextFile", false);
		JsonObject capabilities = new JsonObject();
		capabilities.add("fs", files);
		capabilities.addProperty("terminal", false);
		JsonObject params = new JsonObject();
		params.addProperty("protocolVersion", PROTOCOL_VERSION);
		params.add("clientCapabilities", capabilities);
		request("initialize", params, result -> openSession());
	}

	private void openSession() throws IOException {
		Server address = server.start();
		JsonObject authorization = new JsonObject();
		authorization.addProperty("name", "Authorization");
		authorization.addProperty("value", "Bearer " + address.token());
		JsonArray headers = new JsonArray();
		headers.add(authorization);
		JsonObject entry = new JsonObject();
		entry.addProperty("type", "http");
		entry.addProperty("name", SERVER);
		entry.addProperty("url", address.url());
		entry.add("headers", headers);
		JsonArray servers = new JsonArray();
		servers.add(entry);

		JsonObject params = new JsonObject();
		params.addProperty("cwd", folder.toAbsolutePath().toString());
		params.add("mcpServers", servers);
		request("session/new", params, result -> {
			session = text(result, "sessionId");
			readModels(result);
			chooseWantedModel();

			if (unsent != null) {
				sendPrompt(unsent);
				unsent = null;
			}
		});
	}

	/** Programs tell their models either as a setting of the session, or in the older way as a list of its own. */
	private void readModels(JsonObject result) {
		List<Model> found = new ArrayList<>();

		if (result.get("configOptions") instanceof JsonArray options) {
			for (JsonElement element : options) {
				if (element instanceof JsonObject option && text(option, "id").equals("model") && option.get("options") instanceof JsonArray values) {
					model = text(option, "currentValue");
					addModels(found, values, "value");
				}
			}
		} else if (object(result, "models").get("availableModels") instanceof JsonArray values) {
			model = text(object(result, "models"), "currentModelId");
			addModels(found, values, "modelId");
		}

		if (!found.isEmpty()) {
			models = List.copyOf(found);
		}
	}

	private static void addModels(List<Model> models, JsonArray values, String id) {
		for (JsonElement element : values) {
			if (element instanceof JsonObject value) {
				String name = text(value, "name");
				models.add(new Model(text(value, id), name.substring(name.lastIndexOf('/') + 1)));
			}
		}
	}

	private void chooseWantedModel() throws IOException {
		if (session == null || wanted.equals(model) || models.stream().noneMatch(candidate -> candidate.id().equals(wanted))) {
			return;
		}

		JsonObject params = new JsonObject();
		params.addProperty("sessionId", session);
		params.addProperty("configId", "model");
		params.addProperty("value", wanted);
		request("session/set_config_option", params, this::readModels);
	}

	private void sendPrompt(String message) throws IOException {
		JsonArray blocks = new JsonArray();

		if (!knowsPrompt) {
			blocks.add(block(prompt + "\n\nThe player writes:"));
			knowsPrompt = true;
		}

		blocks.add(block(message));
		JsonObject params = new JsonObject();
		params.addProperty("sessionId", session);
		params.add("prompt", blocks);
		request("session/prompt", params, result -> {
			if (!text(result, "stopReason").equals("cancelled")) {
				answered();
			}
		});
	}

	private static JsonObject block(String text) {
		JsonObject block = new JsonObject();
		block.addProperty("type", "text");
		block.addProperty("text", text);
		return block;
	}

	private void request(String method, JsonObject params, Answer answer) throws IOException {
		JsonObject message = message(method, params);
		message.addProperty("id", ++lastId);
		waiting.put(lastId, answer);
		write(message);
	}

	private static JsonObject message(String method, JsonObject params) {
		JsonObject message = new JsonObject();
		message.addProperty("jsonrpc", "2.0");
		message.addProperty("method", method);
		message.add("params", params);
		return message;
	}

	@Override
	void receive(JsonObject message) throws IOException {
		if (!message.has("method")) {
			receiveAnswer(message);
		} else if (message.has("id")) {
			write(answerRequest(message));
		} else if (text(message, "method").equals("session/update")) {
			receiveUpdate(object(object(message, "params"), "update"));
		}
	}

	private void receiveAnswer(JsonObject message) throws IOException {
		Answer answer = message.has("id") ? waiting.remove(message.get("id").getAsInt()) : null;

		if (message.has("error")) {
			fail(text(object(message, "error"), "message"));

			if (session == null) {
				endProcess();
			}
		} else if (answer != null) {
			answer.accept(object(message, "result"));
		}
	}

	private void receiveUpdate(JsonObject update) {
		switch (text(update, "sessionUpdate")) {
			case "agent_message_chunk" -> conversation().continueWith(text(object(update, "content"), "text"));
			case "tool_call", "tool_call_update" -> receiveToolCall(update);
			case "config_option_update" -> readModels(update);
			default -> {
			}
		}
	}

	/** The input of a tool is often only known some updates after the call. */
	private void receiveToolCall(JsonObject update) {
		String tool = text(update, "title").replaceFirst("^(mcp__)?" + SERVER + "_+", "").replaceFirst(" \\(.*\\)$", "");
		String status = text(update, "status");

		if (!tool.isEmpty() && !status.equals("pending") && seenTools.add(text(update, "toolCallId"))) {
			conversation().useTool(tool, text(object(update, "rawInput"), "name"));
		}
	}

	/** Says yes to the tools of OneTake and no to everything else. */
	static JsonObject answerRequest(JsonObject message) {
		JsonObject answer = new JsonObject();
		answer.addProperty("jsonrpc", "2.0");
		answer.add("id", message.get("id"));

		if (!text(message, "method").equals("session/request_permission")) {
			JsonObject error = new JsonObject();
			error.addProperty("code", METHOD_NOT_FOUND);
			error.addProperty("message", "OneTake can't do that");
			answer.add("error", error);
			return answer;
		}

		JsonObject params = object(message, "params");
		JsonObject call = object(params, "toolCall");
		boolean allowed = text(call, "title").contains(SERVER) && !DANGEROUS.contains(text(call, "kind"));
		JsonObject outcome = new JsonObject();
		outcome.addProperty("outcome", "cancelled");

		if (params.get("options") instanceof JsonArray options) {
			for (JsonElement element : options) {
				if (element instanceof JsonObject option && text(option, "kind").equals(allowed ? "allow_once" : "reject_once")) {
					outcome.addProperty("outcome", "selected");
					outcome.addProperty("optionId", text(option, "optionId"));
				}
			}
		}

		JsonObject result = new JsonObject();
		result.add("outcome", outcome);
		answer.add("result", result);
		return answer;
	}
}
