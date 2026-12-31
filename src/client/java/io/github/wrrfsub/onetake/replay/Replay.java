package io.github.wrrfsub.onetake.replay;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Type;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import com.google.gson.reflect.TypeToken;

import io.github.wrrfsub.onetake.acting.Performance;
import io.github.wrrfsub.onetake.acting.Track;
import io.github.wrrfsub.onetake.project.Follow;
import io.github.wrrfsub.onetake.project.Json;

/** A replay that is open. Its parts stay on the disk, because they can be bigger than the memory of the game. */
public final class Replay implements AutoCloseable {
	static final String ENDING = ".replay";
	static final String UNFINISHED = ".unfinished";
	private static final int HEAD_BYTES = 17;

	/** @param position where the data is in the unpacked file */
	record Part(int tick, Kind kind, int x, int z, long position, int length) {
	}

	private final String name;
	private final ReplayInfo info;
	private final Performance player;
	private final Map<String, List<Step>> others;
	private final List<Part> parts;
	private final FileChannel data;

	private Replay(String name, ReplayInfo info, Performance player, Map<String, List<Step>> others, List<Part> parts, FileChannel data) {
		this.name = name;
		this.info = info;
		this.player = player;
		this.others = others;
		this.parts = parts;
		this.data = data;
	}

	/** Names of the replays in a folder, the newest first. */
	public static List<String> list(Path folder) throws IOException {
		try (Stream<Path> files = Files.list(folder)) {
			List<Path> replays = new ArrayList<>(files.filter(file -> file.toString().endsWith(ENDING)).toList());
			replays.sort(Comparator.comparingLong((Path file) -> file.toFile().lastModified()).reversed());
			return replays.stream().map(file -> file.getFileName().toString()).map(file -> file.substring(0, file.length() - ENDING.length())).toList();
		}
	}

	static Path file(Path folder, String name) {
		return folder.resolve(name + ENDING);
	}

	public static ReplayInfo info(Path folder, String name) throws IOException {
		try (ZipFile zip = new ZipFile(file(folder, name).toFile())) {
			return read(zip, ReplayWriter.INFO, ReplayInfo.class);
		}
	}

	/** Reads the whole file, which can take some seconds. */
	public static Replay open(Path folder, String name) throws IOException {
		Path unpacked = Files.createTempFile("onetake-", ENDING);

		try (ZipFile zip = new ZipFile(file(folder, name).toFile())) {
			ReplayInfo info = read(zip, ReplayWriter.INFO, ReplayInfo.class);
			Map<String, List<Step>> others = read(zip, ReplayWriter.OTHERS, new TypeToken<Map<String, List<Step>>>() { }.getType());
			Performance player = read(zip, ReplayWriter.PLAYER, Performance.class);
			List<Part> parts = unpack(zip, unpacked);
			return new Replay(name, info, player, others, parts, FileChannel.open(unpacked, StandardOpenOption.READ, StandardOpenOption.DELETE_ON_CLOSE));
		} catch (IOException | RuntimeException e) {
			Files.deleteIfExists(unpacked);
			throw e;
		}
	}

	private static List<Part> unpack(ZipFile zip, Path target) throws IOException {
		List<Part> parts = new ArrayList<>();
		long position = 0;

		try (DataInputStream in = new DataInputStream(new BufferedInputStream(zip.getInputStream(entry(zip, ReplayWriter.PARTS)), 1 << 16));
				OutputStream out = Files.newOutputStream(target)) {
			while (true) {
				byte[] head = in.readNBytes(HEAD_BYTES);

				if (head.length == 0) {
					break;
				} else if (head.length < HEAD_BYTES) {
					throw new EOFException("The replay ends in the middle");
				}

				ByteBuffer buffer = ByteBuffer.wrap(head);
				Part part = new Part(buffer.getInt(), Kind.values()[buffer.get()], buffer.getInt(), buffer.getInt(), position, buffer.getInt());
				byte[] bytes = in.readNBytes(part.length());

				if (bytes.length < part.length()) {
					throw new EOFException("The replay ends in the middle");
				}

				out.write(bytes);
				parts.add(part);
				position += part.length();
			}
		}

		parts.sort(Comparator.comparingInt(Part::tick));
		return parts;
	}

	private static <T> T read(ZipFile zip, String name, Type type) throws IOException {
		return Json.GSON.fromJson(new String(zip.getInputStream(entry(zip, name)).readAllBytes(), StandardCharsets.UTF_8), type);
	}

	private static ZipEntry entry(ZipFile zip, String name) throws IOException {
		ZipEntry entry = zip.getEntry(name);

		if (entry == null) {
			throw new IOException("The replay has no " + name);
		}

		return entry;
	}

	public String name() {
		return name;
	}

	public ReplayInfo info() {
		return info;
	}

	/** What the player who recorded it did. */
	public Performance player() {
		return player;
	}

	/** The names of all other players who were close. */
	public Set<String> others() {
		return others.keySet();
	}

	/** @param who the name of a player, or {@link Follow#PLAYER}. Empty if they weren't there */
	public Optional<Track> track(String who) {
		if (who.equals(Follow.PLAYER) || who.equals(info.playerName())) {
			return Optional.of(new Track(player));
		}

		return Optional.ofNullable(others.get(who)).map(steps -> new Track(Step.everyTick(steps), 0, steps.getFirst().tick()));
	}

	/** In the order in which they happened. */
	List<Part> parts() {
		return parts;
	}

	byte[] read(Part part) throws IOException {
		ByteBuffer buffer = ByteBuffer.allocate(part.length());

		while (buffer.hasRemaining()) {
			if (data.read(buffer, part.position() + buffer.position()) < 0) {
				throw new EOFException("The unpacked replay is too short");
			}
		}

		return buffer.array();
	}

	@Override
	public void close() throws IOException {
		data.close();
	}
}
