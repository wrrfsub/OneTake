package io.github.wrrfsub.onetake.tool;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import io.github.wrrfsub.onetake.mcp.ToolException;
import io.github.wrrfsub.onetake.mcp.ToolResult;

@Timeout(10)
class JobsTest {
	private final Jobs jobs = new Jobs();

	@Test
	void toolsThatAreCalledAtOnceWaitForEachOther() throws Exception {
		try (ExecutorService callers = Executors.newFixedThreadPool(5)) {
			List<ToolResult> expected = IntStream.range(0, 5).mapToObj(number -> ToolResult.text("done " + number)).toList();
			List<Callable<ToolResult>> calls = expected.stream().<Callable<ToolResult>>map(result -> () -> jobs.run(() -> "work", () -> {
				Thread.sleep(20);
				return result;
			})).toList();

			List<Future<ToolResult>> results = callers.invokeAll(calls);

			for (int i = 0; i < results.size(); i++) {
				assertSame(expected.get(i), results.get(i).get());
			}
		}
	}

	@Test
	void theNextOneStartsAfterAFailure() throws Exception {
		assertThrows(ToolException.class, () -> jobs.run(() -> "work", () -> {
			throw new ToolException("no");
		}));

		ToolResult yes = ToolResult.text("yes");
		assertSame(yes, jobs.run(() -> "work", () -> yes));
	}

	@Test
	void thePlayerIsToldInsteadOfWaiting() {
		CompletableFuture<ToolResult> slow = new CompletableFuture<>();
		jobs.submit(() -> "filming", slow::get);

		assertThrows(ToolException.class, () -> jobs.submit(() -> "more", () -> ToolResult.text("no")));
		slow.complete(ToolResult.text("done"));
	}
}
