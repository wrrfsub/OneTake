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
import java.util.stream.IntStream;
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
import io.github.wrrfsub.onetake.acting.Performance;
import io.github.wrrfsub.onetake.acting.Recorder;
import io.github.wrrfsub.onetake.acting.Track;
import io.github.wrrfsub.onetake.camera.CameraPose;
import io.github.wrrfsub.onetake.camera.Easing;
import io.github.wrrfsub.onetake.camera.Keyframe;
import io.github.wrrfsub.onetake.chat.Assistants;
import io.github.wrrfsub.onetake.mcp.McpServer;
import io.github.wrrfsub.onetake.mcp.ToolException;
import io.github.wrrfsub.onetake.mcp.ToolResult;
import io.github.wrrfsub.onetake.project.Burst;
import io.github.wrrfsub.onetake.project.Effects;
import io.github.wrrfsub.onetake.project.Follow;
import io.github.wrrfsub.onetake.project.Key;
import io.github.wrrfsub.onetake.project.Pace;
import io.github.wrrfsub.onetake.project.Project;
import io.github.wrrfsub.onetake.project.Role;
import io.github.wrrfsub.onetake.project.Shot;
import io.github.wrrfsub.onetake.project.ShotCamera;
import io.github.wrrfsub.onetake.project.Text;
import io.github.wrrfsub.onetake.project.Weather;
import io.github.wrrfsub.onetake.project.Workspace;
import io.github.wrrfsub.onetake.replay.ReplayWorld;
import io.github.wrrfsub.onetake.sound.Song;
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
	private static final double IN_VIEW_DEGREES = 15;
	private static final double HEAD_HEIGHT = 1.5;
	private static final float FOLLOWING_FOV = 60;
	private static final int INSPECTED_FPS = 20;
	private static final double SAME_TIME = 0.02;
	private static final double FIREWORK_HEIGHT = 8;
	private static final double SONG_SECONDS = 30;
	private static final double SAME_MOMENT = 0.3;
	private static final double SECOND = 1_000_000_000;
	private static final long NOTICE_MILLIS = 8000;

	private final Workspace workspace;
	private final Library library;
	private final Production production;
	private final Jobs jobs;
	private final Assistants ai;
	private final Supplier<Optional<McpServer.Guest>> guest;
	private final Runnable replays;
	private final FreeCamera camera = new FreeCamera();
	private final MusicPlayer player = new MusicPlayer();

	private String selectedShot;
	/** Selected together with {@link #selectedShot}. */
	private final Set<String> alsoSelected = new HashSet<>();
	private List<Shot> copied = List.of();
	private boolean snapping = true;
	/** What the camera looks at for a moment to take a small picture, or null. */
	private Project.Moment peeked;
	private int selectedKey = -1;
	private double playhead;
	private boolean flying = true;
	private boolean playing;
	private boolean looping;
	private boolean addingKeyframes;
	private boolean isNew;
	private boolean browsing;
	private double browsingSpeed = 1;
	private long lastFrame;

	private Shot pathShot;
	private ShotCamera shotCamera;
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
			Supplier<Optional<McpServer.Guest>> guest, Runnable replays) {
		this.workspace = workspace;
		this.library = library;
		this.production = production;
		this.jobs = jobs;
		this.ai = ai;
		this.guest = guest;
		this.replays = replays;
	}

	/** Forgets what was selected, because the player is in another world now. */
	public void reset() {
		select(-1);
		playhead = 0;
		flying = true;
		playing = false;
		addingKeyframes = false;
		browsing = ReplayWorld.current().isPresent();
		isNew = true;
		notice = Component.empty();

		// An AI that opens a replay goes on working in it.
		if (!browsing || !ai.current().isBusy()) {
			ai.startOver();
		}

		recorder = null;
		rolesOfFirstShot = List.of();
	}

	void open(CameraPose player) {
		if (isNew && browsing) {
			Track track = ReplayWorld.current().orElseThrow().replay().track(Follow.PLAYER).orElseThrow();
			camera.moveTo(viewOf(track, Angle.BEHIND, 0).pose());
			flying = true;
		} else if (isNew || project().shots().isEmpty() || browsing) {
			camera.moveTo(player);
			flying = browsing || project().shots().isEmpty();
		}

		isNew = false;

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

	void showReplays() {
		replays.run();
	}

	FreeCamera camera() {
		return camera;
	}

	/** Moves the preview on. @return the seconds since the last frame */
	double advance() {
		long now = System.nanoTime();
		double seconds = Math.min(0.1, (now - lastFrame) / SECOND);
		lastFrame = now;

		if (Studio.get().isFilming()) {
			playing = false;
			player.stop();
			return seconds;
		}

		if (playing) {
			playOn(seconds);

			if (playhead >= project().seconds()) {
				playhead = project().seconds();
				pause();

				if (looping) {
					togglePlaying();
				}
			}
		}

		playhead = Math.min(playhead, project().seconds());

		if (!playing) {
			now().ifPresent(this::showMoment);
		}

		workspace.setFocus(focus());
		noticeFinishedVideo();
		return seconds;
	}

	/** In replays, the timeline follows the replay, so the picture and the camera fit together. */
	private void playOn(double passed) {
		Project.Moment now = now().orElseThrow();
		Double moment = now.shot().effects().moment();
		Pace pace = now.shot().effects().pace();
		double seconds = now.shot().seconds();
		double world = pace.worldSecond(now.second(), seconds);
		double speed = pace.at(now.second(), seconds);
		ReplayWorld replay = ReplayWorld.current().orElse(null);

		if (replay != null && moment != null && speed > 0 && moment + world < replay.info().seconds() - SAME_TIME) {
			double second = pace.second(replay.second() - moment, seconds);

			if (Math.abs(second - now.second()) < SAME_MOMENT && replay.isPlaying()) {
				playhead += Math.max(0, second - now.second());
				replay.play(speed);
				return;
			}

			replay.seek(moment + world);
			replay.play(speed);
		} else if (replay != null) {
			replay.pause();
		}

		playhead += passed;
	}

	/** Lets the replay show what the shot shows. */
	private void showMoment(Project.Moment now) {
		Double moment = now.shot().effects().moment();

		if (moment != null) {
			ReplayWorld.current().ifPresent(replay -> replay.seek(moment + worldSecond(now)));
		}
	}

	private static double worldSecond(Project.Moment now) {
		return now.shot().effects().pace().worldSecond(now.second(), now.shot().seconds());
	}

	/** Whether the player looks around in the replay instead of the timeline. */
	boolean isBrowsing() {
		return browsing;
	}

	/** Goes to a moment of the replay, with a camera that can fly. */
	void browse(double second) {
		ReplayWorld.current().ifPresent(replay -> {
			boolean wasPlaying = browsing && replay.isPlaying();
			startBrowsing();
			replay.seek(Math.clamp(second, 0, replay.info().seconds()));

			if (wasPlaying) {
				replay.play(browsingSpeed);
			}
		});
	}

	private void startBrowsing() {
		startFlying();
		pause();
		browsing = true;
	}

	double browsingSpeed() {
		return browsingSpeed;
	}

	void setBrowsingSpeed(double speed) {
		browsingSpeed = speed;
		ReplayWorld.current().filter(replay -> browsing && replay.isPlaying()).ifPresent(replay -> replay.play(speed));
	}

	double playhead() {
		return playhead;
	}

	void seek(double second) {
		boolean wasPlaying = playing;
		pause();
		browsing = false;
		playhead = Math.clamp(second, 0, project().seconds());
		flying = project().shots().isEmpty();
		selectedKey = -1;
		addingKeyframes = false;

		if (wasPlaying) {
			play();
		}
	}

	boolean isPlaying() {
		return playing || browsing && ReplayWorld.current().filter(ReplayWorld::isPlaying).isPresent();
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

		if (browsing) {
			browse(ReplayWorld.current().map(ReplayWorld::second).orElse(0.0) + (double) frames / Performance.TICKS_PER_SECOND);
			return;
		}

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
		if (isPlaying()) {
			pause();
		} else if (browsing) {
			ReplayWorld.current().ifPresent(replay -> replay.play(browsingSpeed));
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
		browsing = false;
		playing = true;

		if (project.music() != null) {
			Path file = library.media().resolve(project.music());
			player.play(library.programs(), file, project.musicStart() + playhead);
		}
	}

	void pause() {
		playing = false;
		player.stop();

		if (!Studio.get().isFilming()) {
			ReplayWorld.current().ifPresent(ReplayWorld::pause);
		}
	}

	/** Lets the camera look at another moment of the timeline. @param moment or null to end that */
	void peek(Project.Moment moment) {
		peeked = moment;
	}

	/** What the world shows right now. That's the shot at the playhead, if nobody peeks somewhere else. */
	Optional<Project.Moment> pictured() {
		return peeked == null ? now() : Optional.of(peeked);
	}

	/** The shot at the playhead, if the picture shows it. */
	Optional<Project.Moment> now() {
		return browsing ? Optional.empty() : project().at(playhead);
	}

	CameraPose pose() {
		if (peeked != null) {
			return production.camera(peeked.shot()).poseAt(peeked.second());
		}

		Optional<Project.Moment> now = flying ? Optional.empty() : now();
		return now.map(moment -> cameraOf(moment.shot()).poseAt(moment.second())).orElse(camera.pose());
	}

	ShotCamera cameraOf(Shot shot) {
		if (shot != pathShot) {
			shotCamera = production.camera(shot);
			pathShot = shot;
		}

		return shotCamera;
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
		alsoSelected.clear();
	}

	/** All selected shots, in the order of the timeline. */
	List<Integer> selection() {
		List<Shot> shots = project().shots();
		return IntStream.range(0, shots.size()).filter(i -> isSelected(shots.get(i))).boxed().toList();
	}

	boolean isSelected(Shot shot) {
		return shot.name().equals(selectedShot) || selectedShot != null && alsoSelected.contains(shot.name());
	}

	/** Adds a shot to the selection, or takes it out. */
	void toggleSelected(int shot) {
		String name = project().shots().get(shot).name();

		if (!isSelected(project().shots().get(shot))) {
			if (selectedShot != null) {
				alsoSelected.add(selectedShot);
			}

			selectedShot = name;
		} else {
			alsoSelected.remove(name);

			if (name.equals(selectedShot)) {
				selectedShot = alsoSelected.stream().findFirst().orElse(null);
				alsoSelected.remove(selectedShot);
			}
		}

		selectedKey = -1;
	}

	/** Selects everything from the selected shot to this one. */
	void selectTo(int shot) {
		int from = selectedShot() < 0 ? shot : selectedShot();
		alsoSelected.clear();
		IntStream.rangeClosed(Math.min(from, shot), Math.max(from, shot)).forEach(i -> alsoSelected.add(project().shots().get(i).name()));
		selectedShot = project().shots().get(from).name();
		selectedKey = -1;
	}

	void selectAll() {
		if (!project().shots().isEmpty()) {
			select(0);
			selectTo(project().shots().size() - 1);
		}
	}

	/** Selects a keyframe without going there. */
	void pickKey(int shot, int key) {
		select(shot);
		selectedKey = key;
	}

	void selectKey(int shot, int key) {
		pause();
		seek(project().startOf(shot) + project().shots().get(shot).keys().get(key).at());
		select(shot);
		selectedKey = key;
	}

	/**
	 * Remembers what the camera sees at the playhead. One keyframe after the other makes the shot longer, until the player
	 * does something else.
	 */
	void setKeyframe() {
		Optional<Project.Moment> now = project().at(playhead);

		if (now.isEmpty() || browsing && !addingKeyframes) {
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
			double last = shot.keys().getLast().at();
			double inReplay = secondInReplay(shot);

			if (inReplay > last + Shot.MIN_SECONDS) {
				shot = shot.extended(inReplay - shot.seconds());
			} else {
				shot = shot.keys().size() > 1 ? shot.extended(NEXT_KEYFRAME_SECONDS) : shot;
			}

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

	/** @return how far the replay is after the start of the shot, in seconds of the shot */
	private double secondInReplay(Shot shot) {
		Effects effects = shot.effects();
		return effects.moment() == null ? 0
				: ReplayWorld.current().map(replay -> effects.pace().second(replay.second() - effects.moment(), shot.seconds())).orElse(0.0);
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
				null, null, Weather.CLEAR, false, null, effectsOfNext()))) {
			playhead += NEW_SHOT_SECONDS - 1.0 / project().size().fps();
			flying = true;
			addingKeyframes = true;
			browsing = ReplayWorld.current().isPresent();
			notify(Component.translatable(browsing ? "onetake.editor.shot_started_replay" : "onetake.editor.shot_started"));
		}
	}

	/** Adds a shot that moves the camera around what is in the middle of the picture. In replays, it goes along if that is a player. */
	void addMove(Move move) {
		CameraPose view = pose();
		Optional<Person> person = personInView(view);
		Vec3 focus = person.map(Person::head).orElseGet(() -> focusOf(view));
		List<Key> keys = Shot.steady(move.views(view, focus), move.seconds(), Easing.BOTH);
		Effects effects = effectsOfNext();

		if (person.isPresent()) {
			keys = keys.stream().map(key -> new Key(key.at(), person.get().along(key))).toList();
			effects = effects.withFollow(new Follow(person.get().name(), false));
		}

		addAndPlay(new Shot(project().freeName(), move.seconds(), keys, Easing.BOTH, null, null, Weather.CLEAR, effects.roles().isEmpty(), null, effects));
	}

	/** Adds a shot in which the camera goes along with somebody in the replay. */
	void follow(String who, Angle angle) {
		ReplayWorld replay = ReplayWorld.current().orElseThrow();
		Track track = replay.replay().track(who).orElseThrow();
		double moment = replay.second();
		addAndPlay(new Shot(project().freeName(), Angle.SECONDS, List.of(new Key(0, viewOf(track, angle, moment))), Easing.NONE, null, null, Weather.CLEAR, false, null,
				effectsOfNext().withFollow(new Follow(who, true))));
	}

	private static Keyframe viewOf(Track track, Angle angle, double second) {
		return new Keyframe(track.toWorld(angle.offset(), second, true), track.toWorld(angle.target(), second, true), FOLLOWING_FOV);
	}

	private void addAndPlay(Shot shot) {
		if (insert(shot)) {
			play();
		}
	}

	/** @param second when they are looked at, in the replay */
	private record Person(String name, Track track, double second) {
		private Vec3 head() {
			return track.positionAt(second).add(0, HEAD_HEIGHT, 0);
		}

		/** The same view, moved to where they are when the camera gets there. */
		private Keyframe along(Key key) {
			Vec3 moved = track.positionAt(second + key.at()).subtract(track.positionAt(second));
			return new Keyframe(key.view().position().add(moved), key.view().target().add(moved), key.view().fov(), key.view().roll());
		}
	}

	/** The player in the replay who is in the middle of the picture. */
	private static Optional<Person> personInView(CameraPose view) {
		ReplayWorld replay = ReplayWorld.current().orElse(null);

		if (replay == null) {
			return Optional.empty();
		}

		return people().stream()
				.map(name -> new Person(name, replay.replay().track(name).orElseThrow(), replay.second()))
				.filter(person -> person.head().distanceTo(view.position()) < FOCUS_DISTANCE && degreesFromMiddle(view, person) < IN_VIEW_DEGREES)
				.min(Comparator.comparingDouble(person -> degreesFromMiddle(view, person)));
	}

	private static double degreesFromMiddle(CameraPose view, Person person) {
		return view.degreesTo(CameraPose.lookingAt(view.position(), person.head(), view.fov(), 0));
	}

	/** The players in the replay, first the one who recorded it. */
	static List<String> people() {
		return ReplayWorld.current().map(replay -> Stream.concat(Stream.of(replay.info().playerName()), replay.replay().others().stream()).toList())
				.orElse(List.of());
	}

	/** Players that were recorded go on in the next shot, so it can show them from another side. */
	private Effects effectsOfNext() {
		return effectsOfNextRoles().withMoment(ReplayWorld.current().map(ReplayWorld::second).orElse(null));
	}

	private Effects effectsOfNextRoles() {
		return now().map(now -> Effects.NONE.withRoles(now.shot().effects().after(now.shot().seconds(), now.shot().seconds()).roles()))
				.orElseGet(() -> Effects.NONE.withRoles(rolesOfFirstShot));
	}

	/** Everybody who is in the world at the playhead. */
	void place(Cast cast) {
		pictured().ifPresentOrElse(
				now -> cast.show(library.cast(now.shot()), worldSecond(now)),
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
			library.save(name, List.of(finished.finish()));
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

	/** Lets something happen at the playhead, where the camera looks. */
	void addBurst(Burst.Kind kind) {
		now().ifPresent(now -> {
			Vec3 place = focusOf(pose());
			Burst burst = new Burst(now.second(), kind, kind == Burst.Kind.FIREWORK ? place.add(0, FIREWORK_HEIGHT, 0) : place, null);
			changeShot(now.index(), old -> old.withEffects(old.effects().withBursts(Stream.concat(old.effects().bursts().stream(), Stream.of(burst))
					.sorted(Comparator.comparingDouble(Burst::at)).limit(Effects.MAX_BURSTS).toList())));
		});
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

		if (!browsing) {
			pause();
		}

		int index = project.at(playhead).map(now -> now.index() + 1).orElse(0);
		workspace.change(old -> old.withShotAt(index, shot));
		select(index);
		playhead = project().startOf(index);
		return true;
	}

	/** The selected shot, or the one at the playhead, or -1. */
	int currentShot() {
		return selectedShot() >= 0 ? selectedShot() : now().map(Project.Moment::index).orElse(-1);
	}

	/** The selected shots, or the one at the playhead. */
	private List<Integer> currentShots() {
		return selectedShot() >= 0 ? selection() : now().map(now -> List.of(now.index())).orElse(List.of());
	}

	void duplicate() {
		List<Integer> shots = currentShots();

		if (!shots.isEmpty()) {
			insertCopies(shots.stream().map(project().shots()::get).toList(), shots.getLast() + 1);
		}
	}

	void copy() {
		copied = currentShots().stream().map(project().shots()::get).toList();

		if (!copied.isEmpty()) {
			notify(Component.translatable("onetake.editor.copied", copied.size()));
		}
	}

	boolean hasCopied() {
		return !copied.isEmpty();
	}

	/** Puts the copied shots behind the one at the playhead. */
	void paste() {
		if (hasCopied()) {
			insertCopies(copied, project().at(playhead).map(now -> now.index() + 1).orElse(0));
		}
	}

	private void insertCopies(List<Shot> shots, int place) {
		if (project().shots().size() + shots.size() > Project.MAX_SHOTS) {
			notify(Component.translatable("onetake.editor.too_many_shots", Project.MAX_SHOTS));
			return;
		}

		pause();
		workspace.change(old -> {
			Project changed = old;

			for (int i = 0; i < shots.size(); i++) {
				changed = changed.withShotAt(place + i, shots.get(i).named(changed.freeName()));
			}

			return changed;
		});
		seek(project().startOf(place));
		select(place);
		selectTo(place + shots.size() - 1);
	}

	/** Gives the selected shots the colours, the light, the weather and the style of texts of the copied one. */
	void pasteStyle() {
		if (!hasCopied()) {
			return;
		}

		Shot source = copied.getFirst();
		Text written = source.effects().text();
		changeShots(shot -> shot.withTime(source.time(), source.timeEnd()).withWeather(source.weather())
				.withEffects(shot.effects().withLook(source.effects().look()).withShake(source.effects().shake())
						.withText(shot.effects().text().withStyle(written.style()).withPlace(written.place()).withColor(written.color()))));
	}

	/** Moves the selected shots in front of another one. */
	void moveSelection(int place) {
		List<Integer> moved = selection();
		workspace.change(project -> project.withMoved(moved, place));
	}

	/** Cuts away everything of the shot before the playhead, or after it. */
	void trim(boolean start) {
		Project.Moment now = now().orElse(null);

		if (now == null || !canCut(now)) {
			notify(Component.translatable("onetake.editor.cant_split"));
			return;
		}

		pause();
		changeShot(now.index(), shot -> start ? withoutStart(shot, now.second()) : withoutEnd(shot, now.second()));
		playhead = start ? project().startOf(now.index()) : Math.max(0, project().startOf(now.index() + 1) - 1.0 / project().size().fps());
		select(now.index());
	}

	private static boolean canCut(Project.Moment moment) {
		return moment.second() >= Shot.MIN_SECONDS && moment.second() <= moment.shot().seconds() - Shot.MIN_SECONDS;
	}

	Shot withoutStart(Shot shot, double second) {
		return shot.withoutStart(second, cutAt(shot, second));
	}

	Shot withoutEnd(Shot shot, double second) {
		return shot.split(second, cutAt(shot, second), "").getFirst();
	}

	private Keyframe cutAt(Shot shot, double second) {
		return Keyframe.of(production.camera(shot).steadyPoseAt(second));
	}

	boolean isSnapping() {
		return snapping;
	}

	void toggleSnapping() {
		snapping = !snapping;
	}

	void toggleMarker() {
		workspace.change(project -> project.withMarkerToggled(playhead));
	}

	/** Makes all cuts fit the music. */
	void fitToBeat() {
		Optional<Music> heard = music().filter(found -> found.beat().isPresent());

		if (heard.isEmpty()) {
			notify(Component.translatable(project().music() == null ? "onetake.editor.no_music" : "onetake.editor.no_beat"));
			return;
		}

		pause();
		workspace.change(project -> project.onBeat(heard.get().beat().getAsDouble(), heard.get().firstBeat()));
		notify(Component.translatable("onetake.editor.on_beat"));
	}

	/** Goes on with another project of this world. */
	void use(Workspace.Entry entry) {
		startOver();
		workspace.use(entry);
	}

	/** @param copy whether it starts as a copy of this one */
	void createProject(boolean copy) {
		startOver();
		String name = Component.translatable("onetake.editor.project_number", workspace.projects().size() + 1).getString();
		workspace.create(copy ? project().withName(name) : Project.EMPTY.withSize(project().size()).withName(name));
	}

	void removeProject() {
		startOver();
		workspace.remove();
	}

	private void startOver() {
		startFlying();
		pause();
		select(-1);
		playhead = 0;
		addingKeyframes = false;
	}

	/** Cuts the shot at the playhead in two. */
	void split() {
		Optional<Project.Moment> now = now();

		if (now.isEmpty()) {
			return;
		}

		double second = now.get().second();

		if (!canCut(now.get()) || project().shots().size() >= Project.MAX_SHOTS) {
			notify(Component.translatable("onetake.editor.cant_split"));
			return;
		}

		int index = now.get().index();
		List<Shot> parts = now.get().shot().split(second, cutAt(now.get().shot(), second), project().freeName());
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
			List<Integer> removed = selection();
			workspace.change(project -> project.withoutShots(removed));
			select(-1);
			flying |= project().shots().isEmpty();
		}

		addingKeyframes = false;
	}

	/** Does nothing with -1, because the AI can remove a shot while the player changes it. */
	void changeShot(int index, UnaryOperator<Shot> change) {
		if (index >= 0) {
			workspace.change(project -> project.withShot(index, change));
		}
	}

	/** Changes all selected shots. */
	void changeShots(UnaryOperator<Shot> change) {
		List<Integer> shots = selection();
		workspace.change(project -> withShots(project, shots, change));
	}

	void dragShots(UnaryOperator<Shot> change) {
		List<Integer> shots = selection();
		workspace.drag(project -> withShots(project, shots, change));
	}

	private static Project withShots(Project project, List<Integer> shots, UnaryOperator<Shot> change) {
		Project changed = project;

		for (int shot : shots) {
			changed = changed.withShot(shot, change);
		}

		return changed;
	}

	/** @see #changeShot */
	void dragShot(int index, UnaryOperator<Shot> change) {
		if (index >= 0) {
			workspace.drag(project -> project.withShot(index, change));
		}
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
			pathProblems = production.pathProblems(shot, INSPECTED_FPS);
		}

		return pathProblems;
	}

	/** Writes music that is as long as the video. */
	void writeMusic(Song.Mood mood) {
		pause();
		double seconds = project().shots().isEmpty() ? SONG_SECONDS : project().seconds();
		Song song = Song.lasting(seconds, mood, System.nanoTime());

		try {
			jobs.submit(() -> Component.translatable("onetake.editor.writing_music").getString(), () -> {
				String file = library.compose(mood.name().toLowerCase(Locale.ROOT), song);
				workspace.change(project -> project.withMusic(file, 0));
				return ToolResult.text(file);
			});
		} catch (ToolException e) {
			notify(Component.literal(e.getMessage()));
		}
	}

	/** What is known about the music so far. Listening to it takes a moment. */
	Optional<Music> music() {
		String name = project().music();

		if (name == null) {
			heardMusic = null;
			return Optional.empty();
		}

		String version = name + library.media().resolve(name).toFile().lastModified();

		if (!version.equals(heardMusic)) {
			heardMusic = version;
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
		String name = project().name() == null ? "" : project().name().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
		String start = (name.isEmpty() ? "video" : name.substring(0, Math.min(30, name.length()))) + "-";
		int number = 1;

		while (library.videoFile(start + number).toFile().exists()) {
			number++;
		}

		return start + number;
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
