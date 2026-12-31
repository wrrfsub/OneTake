package io.github.wrrfsub.onetake.video;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntUnaryOperator;

import org.junit.jupiter.api.Test;

class TakeReviewTest {
	private static final int WIDTH = 64;
	private static final int HEIGHT = 36;

	@Test
	void likesSteadyTakes() {
		TakeReview review = review(frame -> 100 + frame);

		assertEquals(List.of(), review.problems());
		assertEquals(3, review.pictures().size());
	}

	@Test
	void findsJumps() {
		List<String> problems = review(frame -> frame == 30 ? 220 : 100 + frame).problems();

		assertEquals(1, problems.size());
		assertTrue(problems.getFirst().contains("jumps at 0.50 s to 0.52 s"), problems.getFirst());
	}

	@Test
	void findsDarkParts() {
		List<String> problems = review(frame -> 2 * frame).problems();

		assertEquals(1, problems.size());
		assertTrue(problems.getFirst().contains("almost black at 0.00 s to 0.05 s"), problems.getFirst());
	}

	private static TakeReview review(IntUnaryOperator brightness) {
		TakeReview review = new TakeReview(WIDTH, HEIGHT, 60, 60, 3, List.of());

		for (int frame = 0; frame < 60; frame++) {
			byte[] pixels = new byte[WIDTH * HEIGHT * 4];
			Arrays.fill(pixels, (byte) brightness.applyAsInt(frame));
			review.add(ByteBuffer.wrap(pixels));
		}

		return review;
	}
}
