package io.github.wrrfsub.onetake.replay;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import io.github.wrrfsub.onetake.acting.Performance;
import io.github.wrrfsub.onetake.project.Json;

/** Writes a replay to a file, on its own thread so the game never waits for the disk. */
final class ReplayWriter {
	static final String PARTS = "parts";
	static final String PLAYER = "player.json";
	static final String OTHERS = "others.json";
	static final String INFO = "info.json";

	private final ExecutorService thread = Executors.newSingleThreadExecutor(Thread.ofPlatform().name("OneTake replay").daemon().factory());
	private final Path file;
	private final ZipOutputStream zip;
	private final DataOutputStream out;
	private volatile IOException failure;

	ReplayWriter(Path file) throws IOException {
		this.file = file;
		zip = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(file)));
		zip.setLevel(Deflater.BEST_SPEED);
		zip.putNextEntry(new ZipEntry(PARTS));
		out = new DataOutputStream(new BufferedOutputStream(zip, 1 << 16));
	}

	/** @param x and {@code z} of the chunk, if it's about one */
	void write(int tick, Kind kind, int x, int z, byte[] data) {
		run(() -> {
			out.writeInt(tick);
			out.writeByte(kind.ordinal());
			out.writeInt(x);
			out.writeInt(z);
			out.writeInt(data.length);
			out.write(data);
		});
	}

	void fail(IOException reason) {
		failure = reason;
	}

	/** @return why the replay is broken, or null if it isn't */
	IOException failure() {
		return failure;
	}

	/** Has to be the last call. The result fails if anything went wrong since the start. */
	CompletableFuture<Path> finish(ReplayInfo info, Performance player, Map<String, List<Step>> others) {
		run(() -> {
			out.flush();
			add(PLAYER, player);
			add(OTHERS, others);
			add(INFO, info);
		});
		CompletableFuture<Path> result = CompletableFuture.supplyAsync(this::close, thread);
		thread.shutdown();
		return result;
	}

	private void add(String name, Object content) throws IOException {
		zip.putNextEntry(new ZipEntry(name));
		zip.write(Json.GSON.toJson(content).getBytes(StandardCharsets.UTF_8));
	}

	private Path close() {
		try {
			zip.close();

			if (failure == null) {
				Path finished = file.resolveSibling(file.getFileName().toString().replace(Replay.UNFINISHED, Replay.ENDING));
				return Files.move(file, finished);
			}
		} catch (IOException e) {
			failure = e;
		}

		throw new IllegalStateException("The replay couldn't be saved", failure);
	}

	private interface Work {
		void run() throws IOException;
	}

	private void run(Work work) {
		thread.execute(() -> {
			try {
				if (failure == null) {
					work.run();
				}
			} catch (IOException e) {
				failure = e;
			}
		});
	}
}
