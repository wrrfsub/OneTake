package io.github.wrrfsub.onetake.project;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The projects of the world the player is in, one of which is open. The player and the AI both change it, and every change can be undone. */
public final class Workspace {
	private static final Logger LOGGER = LoggerFactory.getLogger("onetake");
	private static final int MAX_UNDO = 200;

	/** A project of this world, and whether it's the one that is open. */
	public record Entry(Path file, Project project, boolean isOpen) {
	}

	private final Path folder;
	private final Deque<Project> undo = new ArrayDeque<>();
	private final Deque<Project> redo = new ArrayDeque<>();
	private String base;
	private Path file;
	private Project beforeDrag;
	private volatile Project project = Project.EMPTY;
	private volatile String focus = "";

	public Workspace(Path folder) {
		this.folder = folder;
	}

	/** Loads the project of a world that was changed last. */
	public synchronized void open(String world) {
		base = world.replaceAll("[^A-Za-z0-9_-]", "_") + "-" + Integer.toHexString(world.hashCode());
		load(newest());
	}

	/** All projects of this world, in the order they were made. */
	public synchronized List<Entry> projects() {
		List<Entry> entries = new ArrayList<>();

		for (Path found : files()) {
			boolean isOpen = found.equals(file);

			try {
				entries.add(new Entry(found, isOpen ? project : read(found), isOpen));
			} catch (IOException | RuntimeException e) {
				LOGGER.warn("OneTake can't read {}", found, e);
			}
		}

		return entries;
	}

	/** Goes on with another project of this world. */
	public synchronized void use(Entry entry) {
		finishDrag();
		load(entry.file());
		save();
	}

	/** Starts another project for this world. The others stay as they are. */
	public synchronized void create(Project start) {
		finishDrag();

		if (!Files.exists(file)) {
			save();
		}

		int number = 2;

		while (Files.exists(numbered(number))) {
			number++;
		}

		load(numbered(number));
		project = start;
		save();
	}

	/** Takes the open project off the list and goes on with the newest of the others. Its file stays in the folder. */
	public synchronized void remove() {
		finishDrag();
		keepAs(".deleted");
		load(newest());
	}

	private Path newest() {
		return files().stream().max(Comparator.comparingLong(found -> found.toFile().lastModified())).orElseGet(() -> folder.resolve(base + ".json"));
	}

	private Path numbered(int number) {
		return folder.resolve(base + "~" + number + ".json");
	}

	private List<Path> files() {
		if (base == null || !Files.isDirectory(folder)) {
			return List.of();
		}

		Pattern mine = Pattern.compile(Pattern.quote(base) + "(~\\d+)?\\.json");

		try (Stream<Path> files = Files.list(folder)) {
			return files.filter(found -> mine.matcher(found.getFileName().toString()).matches())
					.sorted(Comparator.comparingInt((Path found) -> found.getFileName().toString().length()).thenComparing(Comparator.naturalOrder())).toList();
		} catch (IOException e) {
			LOGGER.error("OneTake can't list the projects", e);
			return List.of();
		}
	}

	/** Files that can't be read are kept next to the new one. */
	private void load(Path opened) {
		file = opened;
		undo.clear();
		redo.clear();
		beforeDrag = null;
		focus = "";
		project = Project.EMPTY;

		if (!Files.exists(file)) {
			return;
		}

		try {
			project = read(file);
		} catch (IOException | RuntimeException e) {
			LOGGER.error("OneTake can't read {}", file, e);
			keepAs(".broken");
		}
	}

	private static Project read(Path file) throws IOException {
		Project saved = Json.GSON.fromJson(Files.readString(file), Project.class);
		return saved == null ? Project.EMPTY : saved;
	}

	public Project project() {
		return project;
	}

	/** What the player looks at in the editor, in words for the AI. */
	public String focus() {
		return focus;
	}

	public void setFocus(String focus) {
		this.focus = focus;
	}

	public synchronized void change(UnaryOperator<Project> change) {
		finishDrag();
		Project changed = change.apply(project);

		if (!changed.equals(project)) {
			remember(project);
			project = changed;
			save();
		}
	}

	/** A change that is still going on, like moving something with the mouse. It counts as one change for undo. */
	public synchronized void drag(UnaryOperator<Project> change) {
		if (beforeDrag == null) {
			beforeDrag = project;
		}

		project = change.apply(project);
	}

	public synchronized void finishDrag() {
		if (beforeDrag != null && !beforeDrag.equals(project)) {
			remember(beforeDrag);
			save();
		}

		beforeDrag = null;
	}

	public synchronized boolean canUndo() {
		return !undo.isEmpty();
	}

	public synchronized boolean canRedo() {
		return !redo.isEmpty();
	}

	public synchronized void undo() {
		step(undo, redo);
	}

	public synchronized void redo() {
		step(redo, undo);
	}

	private void step(Deque<Project> from, Deque<Project> to) {
		finishDrag();

		if (!from.isEmpty()) {
			to.push(project);
			project = from.pop();
			save();
		}
	}

	private void remember(Project old) {
		undo.push(old);
		redo.clear();

		if (undo.size() > MAX_UNDO) {
			undo.removeLast();
		}
	}

	private void save() {
		if (file == null) {
			return;
		}

		try {
			Files.createDirectories(folder);
			Path draft = file.resolveSibling(file.getFileName() + ".new");
			Files.writeString(draft, Json.GSON.toJson(project));
			Files.move(draft, file, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			LOGGER.error("OneTake can't save {}", file, e);
		}
	}

	private void keepAs(String ending) {
		if (!Files.exists(file)) {
			return;
		}

		try {
			Files.move(file, file.resolveSibling(file.getFileName() + ending), StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			LOGGER.error("OneTake can't keep {}", file, e);
		}
	}
}
