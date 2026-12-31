package io.github.wrrfsub.onetake.tool;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

import net.minecraft.client.Minecraft;

import io.github.wrrfsub.onetake.mcp.ToolException;
import io.github.wrrfsub.onetake.project.Project;
import io.github.wrrfsub.onetake.project.Workspace;
import io.github.wrrfsub.onetake.scene.Permission;
import io.github.wrrfsub.onetake.studio.Shoot;
import io.github.wrrfsub.onetake.studio.Studio;

/** What tools do with the game, called from their own threads. */
final class Game {
	private Game() {
	}

	/** Runs something on the render thread and waits for it. */
	static <T> T call(Supplier<T> action) throws Exception {
		return await(Minecraft.getInstance().submit(action));
	}

	/** Runs something on the render thread, unless the player isn't allowed to use a free camera here. */
	static <T> T callWithCamera(Supplier<T> action) throws Exception {
		return call(() -> {
			Permission.filmingProblem(Minecraft.getInstance()).ifPresent(problem -> {
				throw new ToolException(problem);
			});
			return action.get();
		});
	}

	/** Changes the timeline between two frames, because the editor could be drawing it. */
	static void change(Workspace workspace, UnaryOperator<Project> change) throws Exception {
		call(() -> {
			workspace.change(change);
			return workspace;
		});
	}

	static Studio.Report film(Shoot shoot) throws Exception {
		return await(callWithCamera(() -> Studio.get().film(shoot)));
	}

	private static <T> T await(CompletableFuture<T> result) throws Exception {
		try {
			return result.get();
		} catch (ExecutionException e) {
			throw e.getCause() instanceof Exception cause ? cause : e;
		}
	}
}
