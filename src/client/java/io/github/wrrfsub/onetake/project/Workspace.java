package io.github.wrrfsub.onetake.project;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.UnaryOperator;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The project of the world the player is in. The player and the AI both change it, and every change can be undone. */
public final class Workspace {
	private static final Logger LOGGER = LoggerFactory.getLogger("onetake");
	private static final int MAX_UNDO = 200;

	private final Path folder;
	private final Deque<Project> undo = new ArrayDeque<>();
	private final Deque<Project> redo = new ArrayDeque<>();
	private Path file;
	private Project beforeDrag;
	private volatile Project project = Project.EMPTY;
	private volatile String focus = "";

	public Workspace(Path folder) {
		this.folder = folder;
	}

	/** Loads the project of a world. Files that can't be read are kept next to the new one. */
	public synchronized void open(String world) {
		file = folder.resolve(world.replaceAll("[^A-Za-z0-9_-]", "_") + "-" + Integer.toHexString(world.hashCode()) + ".json");
		undo.clear();
		redo.clear();
		beforeDrag = null;
		focus = "";
		project = Project.EMPTY;

		if (!Files.exists(file)) {
			return;
		}

		try {
			Project saved = Json.GSON.fromJson(Files.readString(file), Project.class);
			project = saved == null ? Project.EMPTY : saved;
		} catch (IOException | RuntimeException e) {
			LOGGER.error("OneTake can't read {}", file, e);
			keepBroken();
		}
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

	private void keepBroken() {
		try {
			Files.move(file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			LOGGER.error("OneTake can't keep {}", file, e);
		}
	}
}
