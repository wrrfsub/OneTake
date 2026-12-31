package io.github.wrrfsub.onetake.chat;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/** The AIs that the player can choose from, and the one they chose. */
public final class Assistants implements AutoCloseable {
	/** OpenCode has tools for files and commands, which nobody needs for filming. */
	private static final String OPENCODE_CONFIG = "{\"permission\":{\"*\":\"deny\",\"" + Assistant.SERVER + "_*\":\"allow\"}}";

	private final List<Assistant> all;
	private final BiConsumer<String, String> remember;
	private volatile Assistant current;

	/**
	 * @param folder where the AIs run
	 * @param prompt what they have to know about the editor
	 * @param server starts the MCP server if needed
	 * @param remember saves the id of the chosen AI and of its model
	 */
	public Assistants(Path folder, String prompt, Assistant.ServerStarter server, BiConsumer<String, String> remember) {
		this.all = List.of(
				new ClaudeCode(folder, prompt, server),
				new AcpAgent("opencode", "OpenCode", "opencode", List.of("acp"), Map.of("OPENCODE_CONFIG_CONTENT", OPENCODE_CONFIG),
						folder, prompt, server),
				new AcpAgent("gemini", "Gemini CLI", "gemini", List.of("--acp", "--skip-trust", "--allowed-mcp-server-names", Assistant.SERVER),
						Map.of(), folder, prompt, server));
		this.remember = remember;
		this.current = all.stream().filter(Assistant::isInstalled).findFirst().orElse(all.getFirst());
	}

	/** Goes back to what the player chose the last time. */
	public void restore(String assistant, String model) {
		all.stream().filter(candidate -> candidate.id().equals(assistant)).findFirst().ifPresent(chosen -> {
			current = chosen;

			if (model != null) {
				chosen.useModel(model);
			}
		});
	}

	public List<Assistant> all() {
		return all;
	}

	public Assistant current() {
		return current;
	}

	public void use(Assistant assistant) {
		if (current != assistant) {
			current.stop();
			current = assistant;
		}

		remember.accept(assistant.id(), assistant.model());
		assistant.prepare();
	}

	public void useModel(String model) {
		current.useModel(model);
		remember.accept(current.id(), model);
	}

	public void startOver() {
		all.forEach(Assistant::startOver);
	}

	@Override
	public void close() {
		all.forEach(Assistant::close);
	}
}
