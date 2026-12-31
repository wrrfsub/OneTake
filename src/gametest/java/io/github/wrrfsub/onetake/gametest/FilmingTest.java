package io.github.wrrfsub.onetake.gametest;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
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
import io.github.wrrfsub.onetake.project.VideoSize;
import io.github.wrrfsub.onetake.project.Workspace;
import io.github.wrrfsub.onetake.replay.Replays;
import io.github.wrrfsub.onetake.tool.Jobs;
import io.github.wrrfsub.onetake.tool.Production;
import io.github.wrrfsub.onetake.tool.Tools;
import io.github.wrrfsub.onetake.video.Library;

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
			letServerFollow(world);
			world.getConnection().waitForChunksRender();
			Library library = new Library(folder);
			Workspace workspace = new Workspace(library.projects());
			List<McpTool> tools = Tools.create(library, workspace, new Production(library), new Jobs(), new Replays(library.replays()));
			BlockPos player = context.computeOnClient(minecraft -> minecraft.player.blockPosition());
			GameState before = context.computeOnClient(GameState::of);

			call(context, tools, "scene_info", "{}");
			call(context, tools, "timeline", "{'width': 1280, 'height': 720}");
			world.getServer().runCommand(String.format("fill %d %d %d %d %d %d stone_bricks hollow",
					player.getX() + 20, player.getY(), player.getZ() + 20, player.getX() + 30, player.getY() + 9, player.getZ() + 28));
			world.getConnection().waitForClientboundPackets();
			check(call(context, tools, "find_spots", "{}").contains("Something built, 11 x 9 blocks and 10 high, mostly stone bricks"), "the house is found");
			call(context, tools, "look", "{'views': [" + view(player, 0, 20) + ", " + view(player, 10, 40) + "]}");
			context.runOnClient(minecraft -> minecraft.gui.setScreen(new PauseScreen(true)));
			call(context, tools, "film", "{'name': 'test', 'seconds': 2, 'keyframes': ["
					+ view(player, 0, 20) + ", " + view(player, 6, 20) + "]}");
			check(context.computeOnClient(minecraft -> minecraft.gui.screen() instanceof PauseScreen), "the pause screen comes back");
			context.setScreen(() -> null);

			check(library.take("test").orElseThrow().shows(workspace.project().shots().getFirst(), new VideoSize(1280, 720, 60, false)), "the take is saved");
			call(context, tools, "act", "{'name': 'crowd', 'path': [" + place(player, 3, 4) + ", " + place(player, 3, 12) + "], 'count': 5, 'action': 'dance'}");
			call(context, tools, "compose", "{'name': 'song', 'parts': [{'part': 'drop', 'bars': 1}]}");
			call(context, tools, "film", "{'name': 'effects', 'seconds': 1, 'draft': true, 'weather': 'thunder', 'look': 'film', 'title': 'Test', 'text_style': 'pixel', "
					+ "'world_speed': 2, 'world_speed_end': 0, 'cast': [{'act': 'crowd'}], 'follow': {'who': 'crowd'}, 'force': true, "
					+ "'effects': [{'kind': 'lightning', 'position': " + place(player, 0, 15) + "}, {'kind': 'firework', 'position': " + place(player, 0, 20) + "}], "
					+ "'keyframes': [{'position': [0, 2, -4]}]}");
			call(context, tools, "make_video", "{'name': 'video-" + System.currentTimeMillis() + "'}");
			check(context.computeOnClient(GameState::of).equals(before), "the game is like it was before");

			refuses(context, tools, "film", "{'name': 'blocked', 'seconds': 2, 'keyframes': [" + view(player, 0, -3) + "]}", "touches");
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}

	private static String place(BlockPos player, int east, int south) {
		return "[" + (player.getX() + east) + ".5, " + player.getY() + ", " + (player.getZ() + south) + ".5]";
	}

	private static String view(BlockPos player, int side, int height) {
		return "{'position': [" + (player.getX() + side) + ".5, " + (player.getY() + height) + ".5, " + player.getZ() + ".5], "
				+ "'target': [" + (player.getX() + side) + ".5, " + player.getY() + ", " + (player.getZ() + 30) + "]}";
	}

	private static void refuses(ClientGameTestContext context, List<McpTool> tools, String tool, String arguments, String reason) {
		try {
			call(context, tools, tool, arguments);
		} catch (AssertionError e) {
			check(e.getCause() instanceof ToolException problem && problem.getMessage().contains(reason), "refused because of: " + reason);
			return;
		}

		throw new AssertionError(tool + " should have refused " + arguments);
	}

	/**
	 * The test framework lets the game wait for every tick of the server, and the server waits for the film clock, which
	 * stands still as long as the game waits. A server that sprints doesn't look at the clock.
	 */
	static void letServerFollow(TestSingleplayerContext world) {
		world.getServer().runCommand("tick sprint 1d");
	}

	static String call(ClientGameTestContext context, List<McpTool> tools, String name, String arguments) {
		JsonObject json = JsonParser.parseString(arguments).getAsJsonObject();
		McpTool tool = tools.stream().filter(candidate -> candidate.name().equals(name)).findFirst().orElseThrow();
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

	static void check(boolean condition, String expectation) {
		if (!condition) {
			throw new AssertionError("Expected that " + expectation);
		}
	}
}
