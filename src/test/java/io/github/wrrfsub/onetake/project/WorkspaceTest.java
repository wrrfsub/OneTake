package io.github.wrrfsub.onetake.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.wrrfsub.onetake.camera.Easing;
import io.github.wrrfsub.onetake.camera.Keyframe;

class WorkspaceTest {
	@TempDir
	private Path folder;
	private Workspace workspace;

	@BeforeEach
	void open() {
		workspace = new Workspace(folder);
		workspace.open("My World");
	}

	@Test
	void remembersTheProjectOfEachWorld() {
		workspace.change(project -> project.with(shot("a", 4)).with(shot("b", 2)).withMusic("song.mp3", 1.5));
		Project saved = workspace.project();

		workspace.open("Other World");
		assertEquals(Project.EMPTY, workspace.project());

		workspace.open("My World");
		assertEquals(saved, workspace.project());
	}

	@Test
	void undoesDragsAsOneChange() {
		workspace.change(project -> project.with(shot("a", 4)));
		workspace.drag(project -> project.withShot(0, shot -> shot.lasting(5)));
		workspace.drag(project -> project.withShot(0, shot -> shot.lasting(6)));
		workspace.finishDrag();
		assertEquals(6, workspace.project().seconds());

		workspace.undo();
		assertEquals(4, workspace.project().seconds());
		workspace.undo();
		assertEquals(Project.EMPTY, workspace.project());
		assertFalse(workspace.canUndo());

		workspace.redo();
		workspace.redo();
		assertEquals(6, workspace.project().seconds());
	}

	@Test
	void keepsFilesItCantRead() throws IOException {
		workspace.change(project -> project.with(shot("a", 4)));
		Path file;

		try (var files = Files.list(folder)) {
			file = files.findFirst().orElseThrow();
		}

		Files.writeString(file, "{\"shots\": [{\"name\": \"a\"");
		workspace.open("My World");

		assertEquals(Project.EMPTY, workspace.project());
		assertTrue(Files.exists(file.resolveSibling(file.getFileName() + ".broken")));
	}

	@Test
	void findsWhatIsShownWhen() {
		Project project = Project.EMPTY.with(shot("a", 4)).with(shot("b", 2)).withShotAt(0, shot("c", 1));

		assertEquals(List.of("c", "a", "b"), project.shots().stream().map(Shot::name).toList());
		assertEquals("c", project.at(0.5).orElseThrow().shot().name());
		assertEquals("a", project.at(1).orElseThrow().shot().name());
		assertEquals(1.5, project.at(6.5).orElseThrow().second(), 1.0E-9);
		assertEquals(2, project.at(99).orElseThrow().second(), 1.0E-9);
		assertEquals("shot-4", project.freeName());
	}

	@Test
	void keyframesStayInOrder() {
		Shot shot = shot("a", 4).withKey(key(2)).withKey(key(3));

		assertEquals(List.of(0.0, 2.0, 3.0), shot.keys().stream().map(Key::at).toList());
		assertEquals(3 - Shot.MIN_KEY_DISTANCE, shot.withKeyAt(1, 10).keys().get(1).at(), 1.0E-9);
		assertEquals(List.of(0.0, 1.0, 1.5), shot.lasting(2).keys().stream().map(Key::at).toList());
		assertEquals(3, shot.withKey(key(2.01)).keys().size());
		assertThrows(IllegalArgumentException.class, () -> shot.withKeys(List.of(key(3), key(2))));
	}

	@Test
	void steadyKeyframesNeverShareATime() {
		Vec3 position = new Vec3(0, 70, 0);
		List<Keyframe> views = List.of(view(position), view(position), view(position), view(new Vec3(90, 70, 0)));

		assertEquals(4, shot("a", 1).withKeys(Shot.steady(views, 1, Easing.BOTH)).keys().size());
	}

	@Test
	void theTwoPartsOfASplitShotLookLikeTheWholeShot() {
		Shot whole = shot("a", 6).withKeys(List.of(
				new Key(0, view(new Vec3(0, 70, 0))), new Key(2, view(new Vec3(10, 72, 0))), new Key(6, view(new Vec3(40, 75, 5)))))
				.withTime(1000.0, 7000.0);
		ShotCamera camera = new ShotCamera(whole);
		List<Shot> parts = whole.split(3, Keyframe.of(camera.poseAt(3)), "b");
		ShotCamera first = new ShotCamera(parts.getFirst());
		ShotCamera last = new ShotCamera(parts.getLast());

		assertEquals(List.of("a", "b"), parts.stream().map(Shot::name).toList());
		assertEquals(6, parts.getFirst().seconds() + parts.getLast().seconds());
		assertEquals(4000, parts.getFirst().timeEnd());
		assertEquals(4000, parts.getLast().time());

		for (double second = 0; second <= 6; second += 0.5) {
			Vec3 expected = camera.poseAt(second).position();
			Vec3 actual = second < 3 ? first.poseAt(second).position() : last.poseAt(second - 3).position();
			assertEquals(0, expected.distanceTo(actual), 0.6, "at " + second);
		}

		assertThrows(IllegalArgumentException.class, () -> whole.split(0.1, whole.keys().getFirst().view(), "b"));
	}

	@Test
	void readsProjectsFromBeforeThereWereEffects() {
		String shot = Json.GSON.toJson(shot("a", 4)).replaceFirst("\"effects\"", "\"unknown\"");

		assertEquals(Effects.NONE, Json.GSON.fromJson(shot, Shot.class).effects());
	}

	@Test
	void theSecondPartOfASplitShotContinuesTheFirst() {
		Effects effects = new Effects(new Pace(0.5, 0.5), 0.3, Look.WARM, Transition.FLASH, Sound.BOOM, new Text("Title", null, null, null, null, null, null),
				List.of(new Role("walk", 2)), List.of(firework(1), firework(5)), 10.0, null);
		List<Shot> parts = shot("a", 6).withEffects(effects).split(4, key(0).view(), "b");

		assertEquals(effects.withBursts(List.of(firework(1))), parts.getFirst().effects());
		assertEquals(new Effects(new Pace(0.5, 0.5), 0.3, Look.WARM, Transition.CUT, Sound.NONE, Text.NONE,
				List.of(new Role("walk", 4)), List.of(firework(1)), 12.0, null), parts.getLast().effects());
	}

	@Test
	void fadesBetweenShots() {
		Project project = Project.EMPTY.with(shot("a", 4)).with(shot("b", 0.5).withEffects(Effects.NONE.withTransition(Transition.BLACK)))
				.with(shot("c", 4).withEffects(Effects.NONE.withTransition(Transition.FLASH)));

		assertEquals(new Fade(0.35, 0), project.fadeOutOf(0));
		assertEquals(new Fade(0.25, 0), project.fadeInOf(1), "short shots fade faster");
		assertEquals(0, project.fadeOutOf(1).seconds());
		assertEquals(new Fade(0.3, 0xFFFFFF), project.fadeInOf(2));
	}

	@Test
	void aWorldCanHaveSeveralProjects() {
		workspace.change(project -> project.with(shot("a", 4)).withName("Trailer"));
		workspace.create(Project.EMPTY.withName("Short"));
		workspace.change(project -> project.with(shot("b", 2)));

		assertEquals(List.of("Trailer", "Short"), workspace.projects().stream().map(entry -> entry.project().name()).toList());
		assertEquals(List.of(false, true), workspace.projects().stream().map(Workspace.Entry::isOpen).toList());

		workspace.use(workspace.projects().getFirst());
		assertEquals("a", workspace.project().shots().getFirst().name());
		assertFalse(workspace.canUndo(), "undo must not bring shots of the other project");

		workspace.remove();
		assertEquals("Short", workspace.project().name());
		assertEquals(1, workspace.projects().size());

		workspace.open("My World~2");
		assertEquals(Project.EMPTY, workspace.project());
	}

	@Test
	void movesSeveralShotsTogether() {
		Project project = Project.EMPTY.with(shot("a", 1)).with(shot("b", 1)).with(shot("c", 1)).with(shot("d", 1));

		assertEquals(List.of("b", "a", "c", "d"), names(project.withMoved(List.of(0), 2)));
		assertEquals(List.of("a", "c", "b", "d"), names(project.withMoved(List.of(1), 3)));
		assertEquals(List.of("c", "d", "a", "b"), names(project.withMoved(List.of(2, 3), 0)));
		assertEquals(List.of("b", "d", "a", "c"), names(project.withMoved(List.of(0, 2), 4)));
		assertEquals(names(project), names(project.withMoved(List.of(1, 2), 2)));
	}

	@Test
	void fitsCutsToTheBeat() {
		Project project = Project.EMPTY.with(shot("a", 1.9)).with(shot("b", 0.6)).with(shot("c", 3.3)).withMusic("song.wav", 1.1).onBeat(0.5, 0.2);

		assertEquals(List.of(2.0, 0.5, 3.5), project.shots().stream().map(Shot::seconds).toList());
		assertEquals(1.2, project.musicStart(), 1.0E-9);
		assertEquals(0.6, Project.EMPTY.with(shot("a", 0.5)).onBeat(0.3, 0).seconds(), 1.0E-9, "never shorter than a shot can be");
		assertEquals(60, Project.EMPTY.with(shot("a", 60)).onBeat(0.48, 0).seconds(), 0.48);
	}

	@Test
	void textsHaveTheirOwnTime() {
		Text text = Text.NONE.withTitle("Hi").withStyle(Text.Style.CAPTION).withTimes(1.0, 2.0);

		assertEquals(0, text.opacityAt(0.9, 4));
		assertEquals(1, text.opacityAt(1.5, 4));
		assertEquals(0, text.opacityAt(2.1, 4));
		assertEquals(0.8, text.withTimes(null, null).endIn(0.8));
		assertTrue(text.withTimes(5.0, 9.0).startIn(4) < text.withTimes(5.0, 9.0).endIn(4), "a shorter shot still shows its text");
	}

	@Test
	void cuttingAwayTheStartKeepsTheTextAndTheTransition() {
		Shot whole = shot("a", 6).withEffects(Effects.NONE.withTransition(Transition.ZOOM).withSound(Sound.HIT).withText(Text.NONE.withTitle("Hi").withTimes(3.0, 5.0)));
		Shot rest = whole.withoutStart(2, key(0).view());

		assertEquals(4, rest.seconds());
		assertEquals("a", rest.name());
		assertEquals(Transition.ZOOM, rest.effects().transition());
		assertEquals(Sound.HIT, rest.effects().sound());
		assertEquals(Text.NONE.withTitle("Hi").withTimes(1.0, 3.0), rest.effects().text());
	}

	@Test
	void setsAndRemovesMarkers() {
		Project project = Project.EMPTY.withMarkerToggled(3).withMarkerToggled(1);

		assertEquals(List.of(1.0, 3.0), project.markers());
		assertEquals(List.of(1.0), project.withMarkerToggled(3.01).markers());
	}

	@Test
	void readsProjectsFromBeforeTheMusicHadAVolume() {
		Project project = Json.GSON.fromJson("{\"shots\": [], \"music\": \"song.wav\", \"size\": {\"width\": 1920, \"height\": 1080, \"fps\": 60}}", Project.class);

		assertEquals(1, project.musicVolume());
		assertEquals(List.of(), project.markers());
	}

	private static List<String> names(Project project) {
		return project.shots().stream().map(Shot::name).toList();
	}

	private static Shot shot(String name, double seconds) {
		return new Shot(name, seconds, List.of(key(0)), Easing.NONE, null, null, Weather.CLEAR, false, null, null);
	}

	private static Key key(double at) {
		return new Key(at, view(new Vec3(at, 70, 0)));
	}

	private static Keyframe view(Vec3 position) {
		return new Keyframe(position, position.add(0, 0, 10), 60);
	}

	private static Burst firework(double at) {
		return new Burst(at, Burst.Kind.FIREWORK, Vec3.ZERO, null);
	}

	@Test
	void changesTheSpeedOfTheWorldEvenly() {
		Pace pace = new Pace(2, 0.5);
		assertEquals(5, pace.worldSecond(4, 4), 1.0E-9);
		assertEquals(3, pace.second(pace.worldSecond(3, 4), 4), 1.0E-9);
		assertEquals(5, pace.before(1, 4).worldSecond(1, 1) + pace.after(1, 4).worldSecond(3, 3), 1.0E-9);
		assertEquals(0, new Pace(0, 0).second(0, 4), 1.0E-9);
	}
}
