package io.github.wrrfsub.onetake.replay;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;

/** The recorded replays of the player. */
public final class Replays {
	/** A replay that can't be opened, with the reason in words for the player. */
	public static final class UnreadableException extends IOException {
		private static final long serialVersionUID = 1L;

		private UnreadableException(String message, Throwable cause) {
			super(message, cause);
		}
	}

	private final Path folder;

	public Replays(Path folder) {
		this.folder = folder;
	}

	public Path folder() {
		return folder;
	}

	/** Their names, the newest first. */
	public List<String> names() throws IOException {
		return Replay.list(folder);
	}

	public ReplayInfo info(String name) throws IOException {
		return Replay.info(folder, checked(name));
	}

	public void delete(String name) throws IOException {
		Files.delete(Replay.file(folder, checked(name)));
	}

	/** Leaves the world and opens a replay. Can be called from any thread. */
	public CompletableFuture<ReplayWorld> open(String name) {
		return CompletableFuture.supplyAsync(() -> read(name)).thenApplyAsync(ReplayWorld::open, Minecraft.getInstance());
	}

	private Replay read(String name) {
		try {
			ReplayInfo info = info(name);

			if (info.protocol() != SharedConstants.getProtocolVersion()) {
				throw new UnreadableException("This replay is from Minecraft " + info.version() + " and only opens there.", null);
			}

			return Replay.open(folder, name);
		} catch (UnreadableException e) {
			throw new CompletionException(e);
		} catch (IOException | RuntimeException e) {
			throw new CompletionException(new UnreadableException("The replay is broken: " + e.getMessage(), e));
		}
	}

	private String checked(String name) throws IOException {
		if (!names().contains(name)) {
			throw new UnreadableException("There is no replay called " + name + ".", null);
		}

		return name;
	}
}
