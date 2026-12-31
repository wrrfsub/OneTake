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
		Effects effects = new Effects(new Pace(0.5, 0.5), 0.3, Look.WARM, Transition.FLASH, Sound.BOOM, new Text("Title", null, null, null, null),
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
