package io.github.wrrfsub.onetake.tool;

import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import io.github.wrrfsub.onetake.mcp.ToolException;
import io.github.wrrfsub.onetake.mcp.ToolResult;

/** Runs long work one at a time. AI apps give up on slow answers, so they ask again for work that isn't done in time. */
public final class Jobs {
	private static final long PATIENCE_SECONDS = 45;

	/** @param late whether the AI was told to ask for the result again */
	private record Job(Supplier<String> progress, Future<ToolResult> result, AtomicBoolean late) {
		private boolean isRunning() {
			return !result.isDone();
		}
	}

	private final ExecutorService executor = Executors.newSingleThreadExecutor(
			Thread.ofPlatform().daemon().name("OneTake jobs").factory());
	private Job current;

	/** AI apps like to use several tools at once, so this waits for work that is nearly done. */
	ToolResult run(Supplier<String> progress, Callable<ToolResult> work) throws Exception {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(PATIENCE_SECONDS);

		while (true) {
			Job before = current();

			if (before != null && before.isRunning() && !before.late.get()) {
				waitFor(before, deadline);
			}

			try {
				return await(start(progress, work), deadline);
			} catch (BusyException e) {
				if (e.job.late.get() || System.nanoTime() >= deadline) {
					throw e;
				}
			}
		}
	}

	private static void waitFor(Job job, long deadline) throws InterruptedException {
		try {
			job.result.get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
		} catch (ExecutionException | TimeoutException e) {
			// Whoever started it gets to know that.
		}
	}

	private synchronized Job current() {
		return current;
	}

	/** What is being done right now, or empty if nothing is. */
	public synchronized Optional<String> status() {
		return current == null || !current.isRunning() ? Optional.empty() : Optional.of(current.progress.get());
	}

	ToolResult await() throws Exception {
		return await(running(), System.nanoTime() + TimeUnit.SECONDS.toNanos(PATIENCE_SECONDS));
	}

	/** Starts work that the player asked for. */
	public Future<ToolResult> submit(Supplier<String> progress, Callable<ToolResult> work) {
		return start(progress, work).result;
	}

	private synchronized Job start(Supplier<String> progress, Callable<ToolResult> work) {
		if (current != null && current.isRunning()) {
			throw new BusyException(current);
		}

		current = new Job(progress, executor.submit(work), new AtomicBoolean());
		return current;
	}

	private synchronized Job running() {
		if (current == null) {
			throw new ToolException("Nothing was started yet.");
		}

		return current;
	}

	private static ToolResult await(Job job, long deadline) throws Exception {
		try {
			return job.result.get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
		} catch (TimeoutException e) {
			job.late.set(true);
			return ToolResult.text("Not done yet: " + job.progress.get() + ". Call progress to wait for the result.");
		} catch (ExecutionException e) {
			throw e.getCause() instanceof Exception cause ? cause : e;
		}
	}

	private static final class BusyException extends ToolException {
		private static final long serialVersionUID = 1;
		private final transient Job job;

		private BusyException(Job job) {
			super("OneTake is still busy: " + job.progress.get() + ". Call progress to wait for it.");
			this.job = job;
		}
	}
}
