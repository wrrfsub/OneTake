package io.github.wrrfsub.onetake.video;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.github.wrrfsub.onetake.acting.Cast;
import io.github.wrrfsub.onetake.acting.Performance;
import io.github.wrrfsub.onetake.project.Json;
import io.github.wrrfsub.onetake.project.Role;
import io.github.wrrfsub.onetake.project.Shot;

/** The folder with everything OneTake reads and writes. Names from the AI can't lead out of it. */
public final class Library {
	private static final Logger LOGGER = LoggerFactory.getLogger("onetake");
	private static final Pattern NAME = Pattern.compile("[a-z0-9_-]{1,40}");

	private final Path root;
	private final Map<String, Performance> performances = new ConcurrentHashMap<>();

	public Library(Path root) throws IOException {
		this.root = root;

		for (Path folder : List.of(takes(), media(), videos(), programs(), performances(), replays())) {
			Files.createDirectories(folder);
		}
	}

	public static boolean isValidName(String name) {
		return name != null && NAME.matcher(name).matches();
	}

	public Path root() {
		return root;
	}

	public Path programs() {
		return root.resolve("bin");
	}

	/** Where the player puts music and pictures for videos. */
	public Path media() {
		return root.resolve("media");
	}

	/** Where the projects are saved, one for each world. */
	public Path projects() {
		return root.resolve("projects");
	}

	public Path log() {
		return root.resolve("ffmpeg.log");
	}

	public Path takeFile(String name) {
		return takes().resolve(checked(name) + ".mp4");
	}

	public Path videoFile(String name) {
		return videos().resolve(checked(name) + ".mp4");
	}

	public void save(Take take) throws IOException {
		Files.writeString(infoFile(take.shot().name()), Json.GSON.toJson(take));
	}

	public Optional<Take> take(String name) throws IOException {
		Path info = infoFile(name);

		if (!Files.exists(info) || !Files.exists(takeFile(name))) {
			return Optional.empty();
		}

		Take take = Json.GSON.fromJson(Files.readString(info), Take.class);
		return Optional.ofNullable(take).filter(saved -> saved.shot() != null && saved.size() != null);
	}

	/** Where recorded gameplay is saved. */
	public Path replays() {
		return root.resolve("replays");
	}

	/** Where recorded players are saved. */
	private Path performances() {
		return root.resolve("performances");
	}

	private Path performanceFile(String name) {
		return performances().resolve(checked(name) + ".json");
	}

	public void save(String name, Performance performance) throws IOException {
		Files.writeString(performanceFile(name), Json.GSON.toJson(performance));
		performances.put(name, performance);
	}

	public Optional<Performance> performance(String name) {
		Performance known = performances.get(name);

		if (known != null || !isValidName(name) || !Files.exists(performanceFile(name))) {
			return Optional.ofNullable(known);
		}

		try {
			Performance read = Json.GSON.fromJson(Files.readString(performanceFile(name)), Performance.class);
			performances.put(name, read);
			return Optional.of(read);
		} catch (IOException | RuntimeException e) {
			LOGGER.warn("OneTake can't read the performance {}", name, e);
			return Optional.empty();
		}
	}

	/** Names of everything that was recorded, in order. */
	public List<String> allPerformances() throws IOException {
		return list(performances(), "*.json").stream().map(file -> file.substring(0, file.length() - ".json".length())).toList();
	}

	/** The players in a shot. The ones whose recording is gone are left out. */
	public List<Cast.Member> cast(Shot shot) {
		return cast(shot.effects().roles());
	}

	public List<Cast.Member> cast(List<Role> roles) {
		return roles.stream()
				.flatMap(role -> performance(role.performance()).map(found -> new Cast.Member(found, role.start())).stream()).toList();
	}

	public List<String> allMedia() throws IOException {
		return list(media(), "*");
	}

	public Optional<Path> mediaFile(String name) throws IOException {
		return allMedia().contains(name) ? Optional.of(media().resolve(name)) : Optional.empty();
	}

	private Path takes() {
		return root.resolve("takes");
	}

	public Path videos() {
		return root.resolve("videos");
	}

	private Path infoFile(String name) {
		return takes().resolve(checked(name) + ".json");
	}

	private static String checked(String name) {
		if (!isValidName(name)) {
			throw new IllegalArgumentException("Invalid name: " + name);
		}

		return name;
	}

	private static List<String> list(Path folder, String glob) throws IOException {
		List<String> names = new ArrayList<>();

		try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, glob)) {
			for (Path file : files) {
				if (Files.isRegularFile(file)) {
					names.add(file.getFileName().toString());
				}
			}
		}

		names.sort(Comparator.naturalOrder());
		return names;
	}
}
