package io.github.wrrfsub.onetake.gametest;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.core.BlockPos;

import io.github.wrrfsub.onetake.mcp.McpTool;
import io.github.wrrfsub.onetake.mcp.ToolException;
import io.github.wrrfsub.onetake.mcp.ToolResult;
import io.github.wrrfsub.onetake.tool.Tools;
import io.github.wrrfsub.onetake.video.Library;
import io.github.wrrfsub.onetake.video.Take;

/** Films in a real world, the way an AI does it. */
public final class FilmingTest implements FabricClientGameTest {
	private static final int TIMEOUT_TICKS = 20 * 120;

	private record GameState(int width, int height, boolean vsync, boolean pauseOnLostFocus, boolean hudHidden, float rain) {
		private static GameState of(Minecraft minecraft) {
			return new GameState(
					minecraft.getWindow().getWidth(),
					minecraft.getWindow().getHeight(),
					minecraft.options.enableVsync().get(),
					minecraft.options.pauseOnLostFocus,
					minecraft.gui.hud.isHidden(),
					minecraft.level.getRainLevel(1));
		}
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		Path folder = FabricLoader.getInstance().getGameDir().resolve("onetake");

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			Library library = new Library(folder);
			BlockPos player = context.computeOnClient(minecraft -> minecraft.player.blockPosition());
			GameState before = context.computeOnClient(GameState::of);

			call(context, library, "scene_info", "{}");
			world.getServer().runCommand(String.format("fill %d %d %d %d %d %d stone_bricks hollow",
					player.getX() + 20, player.getY(), player.getZ() + 20, player.getX() + 30, player.getY() + 9, player.getZ() + 28));
			world.getConnection().waitForClientboundPackets();
			check(call(context, library, "find_spots", "{}").contains("Something built, 11 x 9 blocks and 10 high, mostly stone bricks"), "the house is found");
			call(context, library, "look", "{'views': [" + view(player, 0, 20) + ", " + view(player, 10, 40) + "]}");
			context.runOnClient(minecraft -> minecraft.gui.setScreen(new PauseScreen(true)));
			call(context, library, "film", "{'name': 'test', 'seconds': 2, 'width': 1280, 'height': 720, 'keyframes': ["
					+ view(player, 0, 20) + ", " + view(player, 6, 20) + "]}");
			check(context.computeOnClient(minecraft -> minecraft.gui.screen() instanceof PauseScreen), "the pause screen comes back");
			context.setScreen(() -> null);

			check(library.take("test").orElseThrow().equals(new Take("test", 1280, 720, 60, 120)), "the take is saved");
			call(context, library, "make_video", "{'name': 'video-" + System.currentTimeMillis() + "', 'clips': [{'take': 'test', 'seconds': 1}]}");
			check(context.computeOnClient(GameState::of).equals(before), "the game is like it was before");

			refuses(context, library, "film", "{'name': 'blocked', 'seconds': 2, 'keyframes': [" + view(player, 0, -3) + "]}", "touches");
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}

	private static String view(BlockPos player, int side, int height) {
		return "{'position': [" + (player.getX() + side) + ".5, " + (player.getY() + height) + ".5, " + player.getZ() + ".5], "
				+ "'target': [" + (player.getX() + side) + ".5, " + player.getY() + ", " + (player.getZ() + 30) + "]}";
	}

	private static void refuses(ClientGameTestContext context, Library library, String tool, String arguments, String reason) {
		try {
			call(context, library, tool, arguments);
		} catch (AssertionError e) {
			check(e.getCause() instanceof ToolException problem && problem.getMessage().contains(reason), "refused because of: " + reason);
			return;
		}

		throw new AssertionError(tool + " should have refused " + arguments);
	}

	private static String call(ClientGameTestContext context, Library library, String name, String arguments) {
		JsonObject json = JsonParser.parseString(arguments).getAsJsonObject();
		McpTool tool = Tools.create(library).stream().filter(candidate -> candidate.name().equals(name)).findFirst().orElseThrow();
		CompletableFuture<ToolResult> result = CompletableFuture.supplyAsync(() -> {
			try {
				return tool.call(json);
			} catch (Exception e) {
				throw new AssertionError(name + " failed", e);
			}
		});
		context.waitFor(minecraft -> result.isDone(), TIMEOUT_TICKS);

		try {
			return result.join().toString();
		} catch (CompletionException e) {
			throw (AssertionError) e.getCause();
		}
	}

	private static void check(boolean condition, String expectation) {
		if (!condition) {
			throw new AssertionError("Expected that " + expectation);
		}
	}
}
