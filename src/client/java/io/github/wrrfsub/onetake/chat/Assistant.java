package io.github.wrrfsub.onetake.chat;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

/**
 * An AI program on this computer that the player can chat with, using the account they have there. It runs in the
 * background and exchanges one JSON message per line. It only gets the tools of OneTake.
 */
public abstract class Assistant implements AutoCloseable {
	static final String SERVER = "onetake";
	private static final int ERROR_LENGTH = 400;
	private static final long PATIENCE_MILLIS = 25_000;

	/** @param id empty for the one that the program uses by itself */
	public record Model(String id, String name) {
	}

	/** Where the MCP server of the game is. */
	public record Server(String url, String token) {
	}

	@FunctionalInterface
	public interface ServerStarter {
		Server start() throws IOException;
	}

	private final String id;
	private final String name;
	private final String program;
	private final Path folder;
	private final Conversation conversation = new Conversation();
	private Process process;
	private volatile boolean busy;
	private volatile long asked;

	/**
	 * @param program the command that starts it
	 * @param folder where it runs
	 */
	Assistant(String id, String name, String program, Path folder) {
		this.id = id;
		this.name = name;
		this.program = program;
		this.folder = folder;
	}

	public final String id() {
		return id;
	}

	public final String name() {
		return name;
	}

	public final boolean isInstalled() {
		return find().isPresent();
	}

	public final Conversation conversation() {
		return conversation;
	}

	/** Whether an answer is on its way. */
	public final boolean isBusy() {
		return busy;
	}

	/** Whether the answer should have started by now. Some programs keep trying without a word if a limit is reached. */
	public final boolean isSilent() {
		return busy && conversation.messages().getLast().speaker() == Conversation.Speaker.PLAYER
				&& System.currentTimeMillis() - asked > PATIENCE_MILLIS;
	}

	/** The models to choose from, as far as they are known. */
	public abstract List<Model> models();

	/** The id of the model that answers. */
	public abstract String model();

	/** The name of the model that answers, or empty if only the program knows. */
	public abstract String modelName();

	public abstract void useModel(String id);

	/** Finds out what the program can do before the player writes something. */
	public void prepare() {
	}

	public final synchronized void send(String message) {
		conversation.add(Conversation.Speaker.PLAYER, message);
		asked = System.currentTimeMillis();
		busy = true;

		try {
			ask(message);
		} catch (IOException e) {
			fail(e.getMessage());
		}
	}

	/** Stops the answer. The conversation goes on with the next message. */
	public synchronized void stop() {
		busy = false;
		endProcess();
	}

	public synchronized void startOver() {
		stop();
		conversation.clear();
	}

	@Override
	public final void close() {
		stop();
	}

	abstract void ask(String message) throws IOException;

	/** Reads one message of the program. */
	abstract void receive(JsonObject message) throws IOException;

	/** Called when the program is gone, also when it was stopped on purpose. */
	void ended() {
	}

	final synchronized boolean isRunning() {
		return process != null && process.isAlive();
	}

	final synchronized void run(ProcessBuilder builder, Path... temporary) throws IOException {
		Path errors = Files.createTempFile("onetake", ".log");
		Process started = builder.directory(folder.toFile()).redirectError(errors.toFile()).start();
		process = started;
		Thread.ofPlatform().daemon().name("OneTake chat").start(() -> {
			try {
				listen(started, errors);
			} finally {
				Stream.concat(Stream.of(temporary), Stream.of(errors)).map(Path::toFile).forEach(File::delete);
			}
		});
	}

	final synchronized void endProcess() {
		if (process != null) {
			process.destroy();
			process = null;
			ended();
		}
	}

	final synchronized void write(JsonObject message) throws IOException {
		Writer input = process.outputWriter(StandardCharsets.UTF_8);
		input.write(message.toString());
		input.write('\n');
		input.flush();
	}

	final void answered() {
		busy = false;
	}

	final void fail(String reason) {
		busy = false;
		conversation.add(Conversation.Speaker.PROBLEM, reason == null || reason.isBlank() ? "Something went wrong." : shorten(reason));
	}

	final String programPath() throws IOException {
		return find().orElseThrow(() -> new IOException(name + " isn't installed on this computer."));
	}

	static String text(JsonObject object, String name) {
		JsonElement value = object == null ? null : object.get(name);
		return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
	}

	static JsonObject object(JsonObject object, String name) {
		return object != null && object.get(name) instanceof JsonObject value ? value : new JsonObject();
	}

	private void listen(Process started, Path errors) {
		try (BufferedReader output = started.inputReader(StandardCharsets.UTF_8)) {
			String line;

			while ((line = output.readLine()) != null) {
				receive(started, line);
			}

			started.waitFor();
			finish(started, Files.readString(errors).strip());
		} catch (IOException e) {
			finish(started, e.getMessage());
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private synchronized void receive(Process sender, String line) throws IOException {
		if (sender != process) {
			return;
		}

		JsonElement message;

		try {
			message = JsonParser.parseString(line);
		} catch (JsonParseException e) {
			return;
		}

		if (message instanceof JsonObject object) {
			receive(object);
		}
	}

	private synchronized void finish(Process ended, String reason) {
		if (ended != process) {
			return;
		}

		process = null;
		ended();

		if (busy) {
			fail(reason == null || reason.isBlank() ? name + " stopped." : reason);
		}
	}

	private static String shorten(String text) {
		return text.length() <= ERROR_LENGTH ? text : text.substring(0, ERROR_LENGTH) + "...";
	}

	/** Games often start without the folders a terminal knows, so this also looks where the installers put it. */
	private Optional<String> find() {
		boolean windows = System.getProperty("os.name").toLowerCase(Locale.ROOT).startsWith("windows");
		List<String> names = windows ? List.of(program + ".exe", program + ".cmd") : List.of(program);
		Path home = Path.of(System.getProperty("user.home"));
		Stream<Path> known = Stream.of(home.resolve(".local/bin"), home.resolve(".claude/local"), home.resolve(".opencode/bin"),
				home.resolve(".npm-global/bin"), home.resolve(".bun/bin"), home.resolve("AppData/Roaming/npm"),
				Path.of("/opt/homebrew/bin"), Path.of("/usr/local/bin"));
		String path = Optional.ofNullable(System.getenv("PATH")).orElse("");
		Stream<Path> usual = Stream.of(path.split(File.pathSeparator)).filter(entry -> !entry.isBlank()).map(Path::of);

		return Stream.concat(usual, known)
				.flatMap(place -> names.stream().map(place::resolve))
				.filter(Files::isExecutable)
				.map(Path::toString)
				.findFirst();
	}
}
