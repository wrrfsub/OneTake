package io.github.wrrfsub.onetake.tool;

import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

import io.github.wrrfsub.onetake.mcp.ToolException;
import io.github.wrrfsub.onetake.mcp.ToolResult;

/** Runs long work one at a time. AI apps give up on slow answers, so they ask again for work that isn't done in time. */
public final class Jobs {
	private static final long PATIENCE_SECONDS = 45;

	private record Job(Supplier<String> progress, Future<ToolResult> result) {
	}

	private final ExecutorService executor = Executors.newSingleThreadExecutor(
			Thread.ofPlatform().daemon().name("OneTake jobs").factory());
	private Job current;

	ToolResult run(Supplier<String> progress, Callable<ToolResult> work) throws Exception {
		return await(start(progress, work));
	}

	/** What is being done right now, or empty if nothing is. */
	public synchronized Optional<String> status() {
		return current == null || current.result.isDone() ? Optional.empty() : Optional.of(current.progress.get());
	}

	ToolResult await() throws Exception {
		return await(running());
	}

	/** Starts work that the player asked for. */
	public Future<ToolResult> submit(Supplier<String> progress, Callable<ToolResult> work) {
		return start(progress, work).result;
	}

	private synchronized Job start(Supplier<String> progress, Callable<ToolResult> work) {
		if (current != null && !current.result.isDone()) {
			throw new ToolException("OneTake is still busy: " + current.progress.get() + ". Call progress to wait for it.");
		}

		current = new Job(progress, executor.submit(work));
		return current;
	}

	private synchronized Job running() {
		if (current == null) {
			throw new ToolException("Nothing was started yet.");
		}

		return current;
	}

	private static ToolResult await(Job job) throws Exception {
		try {
			return job.result.get(PATIENCE_SECONDS, TimeUnit.SECONDS);
		} catch (TimeoutException e) {
			return ToolResult.text("Not done yet: " + job.progress.get() + ". Call progress to wait for the result.");
		} catch (ExecutionException e) {
			throw e.getCause() instanceof Exception cause ? cause : e;
		}
	}
}
