package io.github.wrrfsub.onetake.replay;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.wrrfsub.onetake.acting.Moment;
import io.github.wrrfsub.onetake.acting.Performance;
import io.github.wrrfsub.onetake.acting.Track;

class ReplayTest {
	@TempDir
	private Path folder;

	@Test
	void readsWhatWasWritten() throws Exception {
		ReplayWriter writer = new ReplayWriter(folder.resolve("a" + Replay.UNFINISHED));
		writer.write(3, Kind.STATE, 0, 0, new byte[] {1, 2, 3});
		writer.write(7, Kind.BLOCKS, 4, -5, new byte[0]);
		writer.write(0, Kind.CHUNK, 9, 9, new byte[] {4});
		assertEquals(List.of(), Replay.list(folder), "not finished yet");
		writer.finish(info(), walk(), Map.of("Bob", List.of(new Step(4, 1, 2, 3), new Step(8, 5, 2, 3)))).get();

		assertEquals(List.of("a"), Replay.list(folder));

		try (Replay replay = Replay.open(folder, "a")) {
			assertEquals(info(), replay.info());
			assertEquals(List.of(0, 3, 7), replay.parts().stream().map(Replay.Part::tick).toList(), "chunks from the start are written late");
			assertArrayEquals(new byte[] {1, 2, 3}, replay.read(replay.parts().get(1)));
			assertArrayEquals(new byte[] {4}, replay.read(replay.parts().getFirst()));
			assertEquals(-5, replay.parts().getLast().z());
			assertTrue(replay.track("Alice").isPresent());
			assertTrue(replay.track("Nobody").isEmpty());
			assertEquals(5, replay.track("Bob").orElseThrow().positionAt(8 / 20.0).x, 0.01);
		}
	}

	@Test
	void refusesBrokenFilesWithoutLeavingAnything() throws IOException {
		Files.writeString(folder.resolve("b" + Replay.ENDING), "nothing");
		assertThrows(IOException.class, () -> Replay.open(folder, "b"));
		assertThrows(IOException.class, () -> new Replays(folder).info("../b"));
	}

	@Test
	void fillsInTheTicksBetweenSteps() {
		List<Vec3> positions = Step.everyTick(List.of(new Step(10, 0, 0, 0), new Step(14, 4, 0, 0), new Step(15, 4, 1, 0)));
		assertEquals(6, positions.size());
		assertEquals(new Vec3(2, 0, 0), positions.get(2));
		assertEquals(new Vec3(4, 1, 0), positions.getLast());
	}

	@Test
	void tellsWhatHappens() throws Exception {
		ReplayWriter writer = new ReplayWriter(folder.resolve("c" + Replay.UNFINISHED));
		writer.finish(info(), walk(), Map.of()).get();

		try (Replay replay = Replay.open(folder, "c")) {
			Story story = new Story(replay, 0, 5);
			assertTrue(story.events().contains("1.0 s  Alice hits Bob (2 times until 2.0 s) at [1, 2, 3]"), story.events());
			assertTrue(story.way("player", new Track(walk())).contains("walks, 4 blocks/s east"), story.way("player", new Track(walk())));
			assertEquals("none", new Story(replay, 3, 5).events());
		}
	}

	private static ReplayInfo info() {
		return new ReplayInfo("26.3", 1, "world", new UUID(1, 2), "Alice", 5, 100, 1234, List.of(
				new ReplayEvent(20, ReplayEvent.Type.HIT, "Alice hits Bob", 1, 2, 3), new ReplayEvent(40, ReplayEvent.Type.HIT, "Alice hits Bob", 1, 2, 3)));
	}

	private static Performance walk() {
		return new Performance(IntStream.rangeClosed(0, 100).mapToObj(tick -> new Moment(new Vec3(tick * 0.2, 0, 0), -90, -90, 0, 0, 0, 0, false, 0,
				Pose.STANDING, false, 0, 0)).toList(), List.of(Map.of()), null, false);
	}
}
