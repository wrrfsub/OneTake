package io.github.wrrfsub.onetake.video;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import com.google.gson.Gson;

/** The folder with everything OneTake reads and writes. Names from the AI can't lead out of it. */
public final class Library {
	private static final Pattern NAME = Pattern.compile("[a-z0-9_-]{1,40}");
	private static final Gson GSON = new Gson();

	private final Path root;

	public Library(Path root) throws IOException {
		this.root = root;

		for (Path folder : List.of(takes(), media(), videos(), programs())) {
			Files.createDirectories(folder);
		}
	}

	public static boolean isValidName(String name) {
		return name != null && NAME.matcher(name).matches();
	}

	public Path programs() {
		return root.resolve("bin");
	}

	/** Where the player puts music and pictures for videos. */
	public Path media() {
		return root.resolve("media");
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
		Files.writeString(infoFile(take.name()), GSON.toJson(take));
	}

	public Optional<Take> take(String name) throws IOException {
		Path info = infoFile(name);

		if (!Files.exists(info) || !Files.exists(takeFile(name))) {
			return Optional.empty();
		}

		return Optional.of(GSON.fromJson(Files.readString(info), Take.class));
	}

	public List<Take> allTakes() throws IOException {
		List<Take> takes = new ArrayList<>();

		for (String file : list(takes(), "*.json")) {
			take(file.substring(0, file.length() - ".json".length())).ifPresent(takes::add);
		}

		return takes;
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

	private Path videos() {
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
