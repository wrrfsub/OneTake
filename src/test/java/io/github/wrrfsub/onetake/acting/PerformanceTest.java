package io.github.wrrfsub.onetake.acting;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import io.github.wrrfsub.onetake.project.Json;

class PerformanceTest {
	@Test
	void movesSmoothlyBetweenTicks() {
		Performance performance = performance(moment(0, 350), moment(1, 10), moment(100, 10));

		assertEquals(0.5, performance.at(0.025).position().x, 1.0E-6);
		assertEquals(0, Math.sin(Math.toRadians(performance.at(0.025).yaw())), 1.0E-4);
		assertEquals(1, performance.at(0.06).position().x, "a teleport is not a movement");
		assertEquals(0, performance.at(-3).position().x);
		assertEquals(100, performance.at(9).position().x);
	}

	@Test
	void cutsOffTheWaiting() {
		List<Moment> moments = new ArrayList<>();

		for (int tick = 0; tick < 100; tick++) {
			moments.add(moment(Math.clamp(tick - 40, 0, 20), 0));
		}

		Performance trimmed = performance(moments.toArray(Moment[]::new)).trimmed();
		assertEquals(31, trimmed.moments().size());
		assertEquals(0, trimmed.moments().getFirst().position().x);
		assertEquals(20, trimmed.moments().getLast().position().x);
		assertEquals(1, performance(moment(3, 0)).trimmed().moments().size());
	}

	@Test
	void walksOverTheGroundToEveryPlace() {
		List<Vec3> path = List.of(new Vec3(0, 64, 0), new Vec3(10, 64, 0), new Vec3(10, 64, 10));
		Performance walk = script(path, Script.Gait.WALK, Script.Deed.NONE, null)
				.perform(place -> new Vec3(place.x, place.x > 5 ? 65 : 64, place.z), Map.of(), null, false);

		assertEquals(20 / 4.317 + 1, walk.seconds(), 0.3);
		assertEquals(0, walk.moments().getLast().position().distanceTo(new Vec3(10, 65, 10)), 0.01);
		assertEquals(0, walk.moments().getLast().pace(), 0.05, "the legs stop");
		assertTrue(walk.moments().stream().anyMatch(moment -> moment.position().distanceTo(new Vec3(10, 65, 0)) < 0.6), "the corner is not skipped");

		for (int i = 1; i < walk.moments().size(); i++) {
			double moved = walk.moments().get(i).position().distanceTo(walk.moments().get(i - 1).position());
			assertTrue(moved < 0.4, "a jump of " + moved + " at " + i);
		}
	}

	@Test
	void fliesThroughEveryPlace() {
		List<Vec3> path = List.of(new Vec3(0, 100, 0), new Vec3(60, 110, 0), new Vec3(60, 90, 60));
		Performance flight = script(path, Script.Gait.GLIDE, Script.Deed.NONE, null).perform(place -> Vec3.ZERO, Map.of(), Skin.builtIn("bird"), true);

		for (Vec3 place : path) {
			assertTrue(flight.moments().stream().anyMatch(moment -> moment.position().distanceTo(place) < 3.5), "it misses " + place);
		}

		assertTrue(flight.seconds() < 12, "it circles around for " + flight.seconds() + " s");
		assertTrue(flight.moments().stream().allMatch(Moment::gliding));
	}

	@Test
	void fightersLookAtEachOther() {
		Performance fight = script(List.of(new Vec3(0, 64, 0)), Script.Gait.WALK, Script.Deed.FIGHT, new Vec3(3, 65.6, 0)).perform(place -> place, Map.of(), null, false);

		assertTrue(fight.moments().stream().anyMatch(moment -> moment.swing() > 0.5));
		assertTrue(fight.moments().stream().allMatch(moment -> Math.abs(moment.yaw() + 90) < 25 && moment.position().distanceTo(new Vec3(0, 64, 0)) < 1.7));
	}

	private static Script script(List<Vec3> path, Script.Gait gait, Script.Deed deed, Vec3 lookAt) {
		return new Script(path, gait, deed, lookAt, 0, 1, false, 0);
	}

	@Test
	void survivesSaving() {
		Performance performance = performance(moment(1, 20), moment(2, 30));

		assertEquals(performance, Json.GSON.fromJson(Json.GSON.toJson(performance), Performance.class));
		assertThrows(RuntimeException.class, () -> Json.GSON.fromJson("{\"moments\": [], \"outfits\": []}", Performance.class));
	}

	private static Performance performance(Moment... moments) {
		return new Performance(List.of(moments), List.of(Map.of()), null, false);
	}

	private static Moment moment(double x, float yaw) {
		return new Moment(new Vec3(x, 64, 0), yaw, yaw, 0, 0, 0, 0, false, 0, Pose.STANDING, false, 0, 0);
	}
}
