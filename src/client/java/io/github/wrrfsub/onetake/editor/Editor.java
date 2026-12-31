package io.github.wrrfsub.onetake.editor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.github.wrrfsub.onetake.acting.Cast;
import io.github.wrrfsub.onetake.acting.Recorder;
import io.github.wrrfsub.onetake.camera.CameraPath;
import io.github.wrrfsub.onetake.camera.CameraPose;
import io.github.wrrfsub.onetake.camera.Easing;
import io.github.wrrfsub.onetake.camera.Keyframe;
import io.github.wrrfsub.onetake.chat.Assistants;
import io.github.wrrfsub.onetake.mcp.McpServer;
import io.github.wrrfsub.onetake.mcp.ToolException;
import io.github.wrrfsub.onetake.mcp.ToolResult;
import io.github.wrrfsub.onetake.project.Effects;
import io.github.wrrfsub.onetake.project.Key;
import io.github.wrrfsub.onetake.project.Project;
import io.github.wrrfsub.onetake.project.Role;
import io.github.wrrfsub.onetake.project.Shot;
import io.github.wrrfsub.onetake.project.Workspace;
import io.github.wrrfsub.onetake.studio.Studio;
import io.github.wrrfsub.onetake.tool.Jobs;
import io.github.wrrfsub.onetake.tool.Production;
import io.github.wrrfsub.onetake.video.Ffmpeg;
import io.github.wrrfsub.onetake.video.Library;
import io.github.wrrfsub.onetake.video.Music;

/** What the player does in the editor, apart from how it looks. */
public final class Editor {
	private static final Logger LOGGER = LoggerFactory.getLogger("onetake");
	private static final double NEW_SHOT_SECONDS = 4;
	private static final double NEXT_KEYFRAME_SECONDS = 3;
	private static final double FOCUS_DISTANCE = 64;
	private static final double DEFAULT_FOCUS_DISTANCE = 12;
	private static final int INSPECTED_FPS = 20;
	private static final double SAME_TIME = 0.02;
	private static final double SECOND = 1_000_000_000;
	private static final long NOTICE_MILLIS = 8000;

	private final Workspace workspace;
	private final Library library;
	private final Production production;
	private final Jobs jobs;
	private final Assistants ai;
	private final Supplier<Optional<McpServer.Guest>> guest;
	private final FreeCamera camera = new FreeCamera();
	private final MusicPlayer player = new MusicPlayer();

	private String selectedShot;
	private int selectedKey = -1;
	private double playhead;
	private boolean flying = true;
	private boolean playing;
	private boolean looping;
	private boolean addingKeyframes;
	private long lastFrame;

	private Shot pathShot;
	private CameraPath path;
	private Project checkedProject;
	private Set<String> filmed = Set.of();
	private String heardMusic;
	private CompletableFuture<Music> music;
	private Future<ToolResult> video;
	private Component notice = Component.empty();
	private long noticeTime;
	private Shot inspectedShot;
	private List<String> pathProblems = List.of();
	private Recorder recorder;
	private String recordedShot;
	private List<Role> rolesOfFirstShot = List.of();

	public Editor(Workspace workspace, Library library, Production production, Jobs jobs, Assistants ai,
			Supplier<Optional<McpServer.Guest>> guest) {
		this.workspace = workspace;
		this.library = library;
		this.production = production;
		this.jobs = jobs;
		this.ai = ai;
		this.guest = guest;
	}

	/** Forgets what was selected, because the player is in another world now. */
	public void reset() {
		selectedShot = null;
		selectedKey = -1;
		playhead = 0;
		flying = true;
		playing = false;
		ai.startOver();
		recorder = null;
		rolesOfFirstShot = List.of();
	}

	void open(CameraPose player) {
		if (project().shots().isEmpty()) {
			camera.moveTo(player);
			flying = true;
		}

		lastFrame = System.nanoTime();
		ai.current().prepare();
	}

	void close() {
		pause();
		workspace.finishDrag();
		workspace.setFocus("");
	}

	Workspace workspace() {
		return workspace;
	}

	Project project() {
		return workspace.project();
	}

	Production production() {
		return production;
	}

	Library library() {
		return library;
	}

	Assistants ai() {
		return ai;
	}

	/** The AI app outside of the game that used the tools last. */
	Optional<McpServer.Guest> guest() {
		return guest.get();
	}

	FreeCamera camera() {
		return camera;
	}

	/** Moves the preview on. @return the seconds since the last frame */
	double advance() {
		long now = System.nanoTime();
		double seconds = Math.min(0.1, (now - lastFrame) / SECOND);
		lastFrame = now;

		if (playing) {
			playhead += seconds;

			if (playhead >= project().seconds()) {
				playhead = project().seconds();
				pause();

				if (looping) {
					togglePlaying();
				}
			}
		}

		playhead = Math.min(playhead, project().seconds());
		workspace.setFocus(focus());
		noticeFinishedVideo();
		return seconds;
	}

	double playhead() {
		return playhead;
	}

	void seek(double second) {
		boolean wasPlaying = playing;
		pause();
		playhead = Math.clamp(second, 0, project().seconds());
		flying = project().shots().isEmpty();
		selectedKey = -1;
		addingKeyframes = false;

		if (wasPlaying) {
			play();
		}
	}

	boolean isPlaying() {
		return playing;
	}

	boolean isLooping() {
		return looping;
	}

	void toggleLooping() {
		looping = !looping;
	}

	/** @param frames negative to go back */
	void step(int frames) {
		pause();
		seek(playhead + (double) frames / project().size().fps());
	}

	/** Goes to the next keyframe on the timeline, or to the one before. */
	void jumpToKeyframe(boolean forward) {
		Project project = project();
		int shot = -1;
		int key = -1;
		double best = forward ? Double.MAX_VALUE : -1;

		for (int i = 0; i < project.shots().size(); i++) {
			for (int k = 0; k < project.shots().get(i).keys().size(); k++) {
				double at = project.startOf(i) + project.shots().get(i).keys().get(k).at();

				if (forward ? at > playhead + SAME_TIME && at < best : at < playhead - SAME_TIME && at >= best) {
					best = at;
					shot = i;
					key = k;
				}
			}
		}

		if (shot >= 0) {
			pause();
			selectKey(shot, key);
		}
	}

	void togglePlaying() {
		if (playing) {
			pause();
		} else {
			if (playhead >= project().seconds() - 0.01) {
				playhead = 0;
			}

			play();
		}
	}

	private void play() {
		Project project = project();

		if (project.shots().isEmpty()) {
			return;
		}

		flying = false;
		playing = true;

		if (project.music() != null) {
			Path file = library.media().resolve(project.music());
			player.play(library.programs(), file, project.musicStart() + playhead);
		}
	}

	void pause() {
		playing = false;
		player.stop();
	}

	/** The shot at the playhead. */
	Optional<Project.Moment> now() {
		return project().at(playhead);
	}

	CameraPose pose() {
		Optional<Project.Moment> now = flying ? Optional.empty() : now();
		return now.map(moment -> moment.shot().poseAt(pathOf(moment.shot()), moment.second())).orElse(camera.pose());
	}

	CameraPath pathOf(Shot shot) {
		if (shot != pathShot) {
			path = shot.path();
			pathShot = shot;
		}

		return path;
	}

	boolean isFlying() {
		return flying;
	}

	/** Lets go of the timeline, so the player can move the camera. */
	void startFlying() {
		if (!flying) {
			camera.moveTo(pose());
			pause();
			flying = true;
		}
	}

	int selectedShot() {
		return selectedShot == null ? -1 : project().indexOf(selectedShot);
	}

	int selectedKey() {
		int shot = selectedShot();
		return shot >= 0 && selectedKey < project().shots().get(shot).keys().size() ? selectedKey : -1;
	}

	void select(int shot) {
		selectedShot = shot < 0 ? null : project().shots().get(shot).name();
		selectedKey = -1;
	}

	void selectKey(int shot, int key) {
		seek(project().startOf(shot) + project().shots().get(shot).keys().get(key).at());
		select(shot);
		selectedKey = key;
	}

	/**
	 * Remembers what the camera sees at the playhead. One keyframe after the other makes the shot longer, until the player
	 * does something else.
	 */
	void setKeyframe() {
		Optional<Project.Moment> now = now();

		if (now.isEmpty()) {
			addShot();
			return;
		}

		CameraPose view = pose();
		camera.moveTo(view);
		Keyframe keyframe = Keyframe.of(view);
		int index = now.get().index();
		int selected = selectedShot() == index ? selectedKey() : -1;

		if (selected >= 0 && !addingKeyframes) {
			changeShot(index, shot -> shot.withView(selected, keyframe));
			notify(Component.translatable("onetake.editor.keyframe_changed", selected + 1));
			return;
		}

		Shot shot = now.get().shot();
		double at = now.get().second();

		if (addingKeyframes) {
			shot = shot.keys().size() > 1 ? shot.extended(NEXT_KEYFRAME_SECONDS) : shot;
			at = shot.seconds();
		}

		Shot changed = shot.withKey(new Key(at, keyframe));

		if (changed.keys().size() > Shot.MAX_KEYS) {
			notify(Component.translatable("onetake.editor.too_many_keyframes", Shot.MAX_KEYS));
			return;
		}

		double added = at;
		changeShot(index, old -> changed);
		select(index);
		selectedKey = changed.keys().stream().map(Key::at).toList().indexOf(added);
		playhead = project().startOf(index) + added - (addingKeyframes ? 1.0 / project().size().fps() : 0);
		notify(Component.translatable("onetake.editor.keyframe_added", selectedKey + 1));
	}

	/** Lets the selected keyframe show what the camera sees now. */
	void useView() {
		addingKeyframes = false;
		setKeyframe();
	}

	/** Adds a shot that starts with what the camera sees. */
	void addShot() {
		CameraPose view = pose();
		camera.moveTo(view);

		if (insert(new Shot(project().freeName(), NEW_SHOT_SECONDS, List.of(new Key(0, Keyframe.of(view))), Easing.NONE,
				null, null, true, false, null, effectsOfNext()))) {
			playhead += NEW_SHOT_SECONDS - 1.0 / project().size().fps();
			flying = true;
			addingKeyframes = true;
			notify(Component.translatable("onetake.editor.shot_started"));
		}
	}

	/** Adds a shot that moves the camera around what is in the middle of the picture. */
	void addMove(Move move) {
		CameraPose view = pose();
		List<Key> keys = Shot.steady(move.views(view, focusOf(view)), move.seconds(), Easing.BOTH);

		if (insert(new Shot(project().freeName(), move.seconds(), keys, Easing.BOTH, null, null, true, effectsOfNext().roles().isEmpty(), null, effectsOfNext()))) {
			flying = false;
			play();
		}
	}

	/** Players that were recorded go on in the next shot, so it can show them from another side. */
	private Effects effectsOfNext() {
		return now().map(now -> Effects.NONE.withRoles(now.shot().effects().after(now.shot().seconds()).roles()))
				.orElseGet(() -> Effects.NONE.withRoles(rolesOfFirstShot));
	}

	/** Everybody who is in the world at the playhead. */
	void place(Cast cast) {
		now().ifPresentOrElse(
				now -> cast.show(library.cast(now.shot()), now.second() * now.shot().effects().speed()),
				() -> cast.show(library.cast(rolesOfFirstShot), 0));
	}

	/** Starts to write down what the player does, until they open the editor again. */
	void startRecording() {
		pause();
		recorder = new Recorder();
		recordedShot = currentShot() < 0 ? null : project().shots().get(currentShot()).name();
	}

	public boolean isRecording() {
		return recorder != null;
	}

	/**
	 * Has to be called in every tick.
	 *
	 * @param stop name of the key that stops it
	 */
	public void record(LocalPlayer player, Component stop) {
		recorder.record(player);
		player.sendOverlayMessage(Component.translatable("onetake.editor.recording", String.format(Locale.ROOT, "%.1f", recorder.seconds()), stop));

		if (recorder.isFull()) {
			finishRecording();
		}
	}

	/** Puts what was recorded into the shot that was selected before. */
	public void finishRecording() {
		Recorder finished = recorder;
		recorder = null;

		if (finished.isEmpty()) {
			return;
		}

		String name = freePerformanceName();

		try {
			library.save(name, finished.finish());
		} catch (IOException e) {
			LOGGER.error("OneTake can't save what was recorded", e);
			notify(Component.literal(String.valueOf(e.getMessage())));
			return;
		}

		int shot = recordedShot == null ? -1 : project().indexOf(recordedShot);
		notify(Component.translatable(shot < 0 ? "onetake.editor.recorded_first" : "onetake.editor.recorded", name));

		if (shot >= 0) {
			select(shot);
			toggleRole(name);
			seek(project().startOf(shot));
			select(shot);
		} else {
			rolesOfFirstShot = List.of(new Role(name, 0));
		}
	}

	private String freePerformanceName() {
		int number = 1;

		while (performances().contains("me-" + number)) {
			number++;
		}

		return "me-" + number;
	}

	List<String> performances() {
		try {
			return library.allPerformances();
		} catch (IOException e) {
			LOGGER.error("OneTake can't list the performances", e);
			return List.of();
		}
	}

	boolean hasRole(String performance) {
		List<Role> roles = currentShot() < 0 ? rolesOfFirstShot : project().shots().get(currentShot()).effects().roles();
		return roles.stream().anyMatch(role -> role.performance().equals(performance));
	}

	/** Lets somebody into the current shot, or sends them out. */
	void toggleRole(String performance) {
		boolean leaves = hasRole(performance);
		int shot = currentShot();

		if (shot < 0) {
			rolesOfFirstShot = changed(rolesOfFirstShot, performance, leaves);
		} else {
			changeShot(shot, old -> old.withShowPlayer(leaves && old.showPlayer())
					.withEffects(old.effects().withRoles(changed(old.effects().roles(), performance, leaves))));
		}
	}

	private static List<Role> changed(List<Role> roles, String performance, boolean leaves) {
		List<Role> changed = new ArrayList<>(roles);
		changed.removeIf(role -> role.performance().equals(performance));

		if (!leaves && changed.size() < Effects.MAX_ROLES) {
			changed.add(new Role(performance, 0));
		}

		return changed;
	}

	private static Vec3 focusOf(CameraPose view) {
		Vec3 far = view.position().add(view.direction().scale(FOCUS_DISTANCE));
		HitResult hit = Minecraft.getInstance().level.clip(new ClipContext(
				view.position(), far, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty()));
		boolean useful = hit.getType() != HitResult.Type.MISS && hit.getLocation().distanceTo(view.position()) > 2;
		return useful ? hit.getLocation() : view.position().add(view.direction().scale(DEFAULT_FOCUS_DISTANCE));
	}

	/** Puts a shot behind the one at the playhead, and goes to its start. */
	private boolean insert(Shot shot) {
		Project project = project();

		if (project.shots().size() >= Project.MAX_SHOTS) {
			notify(Component.translatable("onetake.editor.too_many_shots", Project.MAX_SHOTS));
			return false;
		}

		pause();
		int index = now().map(now -> now.index() + 1).orElse(0);
		workspace.change(old -> old.withShotAt(index, shot));
		select(index);
		playhead = project().startOf(index);
		return true;
	}

	/** The selected shot, or the one at the playhead, or -1. */
	int currentShot() {
		return selectedShot() >= 0 ? selectedShot() : now().map(Project.Moment::index).orElse(-1);
	}

	void duplicate() {
		if (currentShot() >= 0) {
			Shot original = project().shots().get(currentShot());
			playhead = project().startOf(currentShot());
			insert(original.named(project().freeName()));
		}
	}

	/** Cuts the shot at the playhead in two. */
	void split() {
		Optional<Project.Moment> now = now();

		if (now.isEmpty()) {
			return;
		}

		double second = now.get().second();

		if (second < Shot.MIN_SECONDS || second > now.get().shot().seconds() - Shot.MIN_SECONDS || project().shots().size() >= Project.MAX_SHOTS) {
			notify(Component.translatable("onetake.editor.cant_split"));
			return;
		}

		int index = now.get().index();
		List<Shot> parts = now.get().shot().split(second, project().freeName());
		workspace.change(old -> old.withShot(index, shot -> parts.getFirst()).withShotAt(index + 1, parts.getLast()));
		select(index + 1);
	}

	/** Deletes the selected keyframe, or the selected shot. */
	void delete() {
		int shot = selectedShot();
		int key = selectedKey();

		if (shot < 0) {
			return;
		}

		if (key >= 0 && project().shots().get(shot).keys().size() > 1) {
			changeShot(shot, old -> old.withoutKey(key));
			selectedKey = -1;
		} else {
			workspace.change(project -> project.withoutShot(shot));
			select(-1);
			flying |= project().shots().isEmpty();
		}

		addingKeyframes = false;
	}

	void changeShot(int index, UnaryOperator<Shot> change) {
		workspace.change(project -> project.withShot(index, change));
	}

	void dragShot(int index, UnaryOperator<Shot> change) {
		workspace.drag(project -> project.withShot(index, change));
	}

	/** The songs in the media folder. */
	List<String> songs() {
		return media("mp3|ogg|wav|flac|m4a|aac|opus");
	}

	/** The logos in the media folder. */
	List<String> pictures() {
		return media("png|jpg|jpeg|webp|gif|bmp");
	}

	private List<String> media(String endings) {
		try {
			return library.allMedia().stream()
					.filter(name -> name.toLowerCase(Locale.ROOT).matches(".*\\.(" + endings + ")")).toList();
		} catch (IOException e) {
			LOGGER.error("OneTake can't list the media folder", e);
			return List.of();
		}
	}

	/** @param song or null for silence */
	void useMusic(String song) {
		pause();
		workspace.change(project -> project.withMusic(song, 0));
	}

	/** Finished videos, the newest first. */
	List<Path> videos() {
		try (Stream<Path> files = Files.list(library.videos())) {
			List<Path> videos = new ArrayList<>(files.filter(file -> file.toString().endsWith(".mp4")).toList());
			videos.sort(Comparator.comparingLong((Path file) -> file.toFile().lastModified()).reversed());
			return videos;
		} catch (IOException e) {
			LOGGER.error("OneTake can't list the videos", e);
			return List.of();
		}
	}

	/** What is wrong with the way the camera of a shot takes. */
	List<String> problemsOf(Shot shot) {
		if (shot != inspectedShot) {
			inspectedShot = shot;
			pathProblems = Production.pathProblems(shot, INSPECTED_FPS);
		}

		return pathProblems;
	}

	/** What is known about the music so far. Listening to it takes a moment. */
	Optional<Music> music() {
		String name = project().music();

		if (name == null) {
			heardMusic = null;
			return Optional.empty();
		}

		if (!name.equals(heardMusic)) {
			heardMusic = name;
			music = CompletableFuture.supplyAsync(() -> {
				try {
					return Music.listen(Ffmpeg.find(library.programs()), library.media().resolve(name));
				} catch (IOException e) {
					LOGGER.warn("OneTake can't listen to {}", name, e);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}

				return null;
			});
		}

		return Optional.ofNullable(music.getNow(null));
	}

	boolean isFilmed(Shot shot) {
		Project project = project();

		if (project != checkedProject && !Studio.get().isFilming()) {
			Set<String> found = new HashSet<>();

			try {
				for (Shot candidate : project.shots()) {
					if (production.isFilmed(candidate, project.size())) {
						found.add(candidate.name());
					}
				}
			} catch (IOException | RuntimeException e) {
				LOGGER.warn("OneTake can't read the takes", e);
			}

			filmed = found;
			checkedProject = project;
		}

		return filmed.contains(shot.name());
	}

	/** Looks for new takes the next time somebody asks. */
	void forgetTakes() {
		checkedProject = null;
	}

	void makeVideo() {
		pause();

		try {
			video = production.start(jobs, project(), freeVideoName());
			notify(Component.empty());
		} catch (ToolException e) {
			notify(Component.literal(e.getMessage()));
		} catch (IOException e) {
			LOGGER.error("OneTake can't make the video", e);
			notify(Component.literal(String.valueOf(e.getMessage())));
		}
	}

	/** What the player should know right now. */
	Component status() {
		boolean fresh = System.currentTimeMillis() - noticeTime < NOTICE_MILLIS;
		return jobs.status().<Component>map(Component::literal).orElse(fresh ? notice : Component.empty());
	}

	private void notify(Component notice) {
		this.notice = notice;
		noticeTime = System.currentTimeMillis();
	}

	boolean isWorking() {
		return jobs.status().isPresent();
	}

	private void noticeFinishedVideo() {
		if (video == null || !video.isDone()) {
			return;
		}

		try {
			video.get();
			notify(Component.translatable("onetake.editor.finished"));
		} catch (ExecutionException e) {
			LOGGER.warn("OneTake couldn't make the video", e.getCause());
			notify(Component.literal(String.valueOf(e.getCause().getMessage())));
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}

		video = null;
	}

	private String freeVideoName() {
		int number = 1;

		while (library.videoFile("video-" + number).toFile().exists()) {
			number++;
		}

		return "video-" + number;
	}

	private String focus() {
		CameraPose pose = pose();
		int shot = selectedShot();
		String selection = shot < 0 ? "nothing is selected"
				: "shot " + selectedShot + (selectedKey() < 0 ? "" : ", keyframe " + (selectedKey() + 1)) + " is selected";
		return String.format(Locale.ROOT, "The player has the editor open: %s, the playhead is at %.2f s, and they look from [%.1f, %.1f, %.1f] with yaw %.0f and pitch %.0f.",
				selection, playhead, pose.position().x, pose.position().y, pose.position().z, pose.yaw(), pose.pitch());
	}

	static CameraPose playerView(Minecraft minecraft) {
		return new CameraPose(minecraft.player.getEyePosition(), minecraft.player.getYRot(), minecraft.player.getXRot(), 60);
	}
}
