package io.github.wrrfsub.onetake.gametest;

import static io.github.wrrfsub.onetake.gametest.FilmingTest.call;
import static io.github.wrrfsub.onetake.gametest.FilmingTest.check;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.TitleScreen;

import io.github.wrrfsub.onetake.editor.EditorScreen;
import io.github.wrrfsub.onetake.mcp.McpTool;
import io.github.wrrfsub.onetake.project.Workspace;
import io.github.wrrfsub.onetake.replay.Replays;
import io.github.wrrfsub.onetake.tool.Jobs;
import io.github.wrrfsub.onetake.tool.Production;
import io.github.wrrfsub.onetake.tool.Tools;
import io.github.wrrfsub.onetake.video.Library;

/** Records how the player runs, and films it again after they have left the world. */
public final class RecordingTest implements FabricClientGameTest {
	private static final int RUN_TICKS = 40;

	@Override
	public void runTest(ClientGameTestContext context) {
		Path folder = FabricLoader.getInstance().getGameDir().resolve("onetake");

		try {
			Library library = new Library(folder);
			Replays replays = new Replays(library.replays());
			Workspace workspace = new Workspace(library.projects());
			List<McpTool> tools = Tools.create(library, workspace, new Production(library), new Jobs(), replays);
			int before = replays.names().size();

			try (TestSingleplayerContext world = context.worldBuilder().create()) {
				world.getConnection().waitForChunksRender();
				press(context, "j");
				context.getInput().holdKeyFor(options -> options.keyUp, RUN_TICKS);
				press(context, "n");
				context.waitTicks(RUN_TICKS / 2);
				press(context, "j");
				context.waitFor(minecraft -> count(replays) > before);
			}

			String open = "{'open': '" + replays.names().getFirst() + "'}";
			check(call(context, tools, "replay", open).contains("The player is in the replay"), "the replay opens from the title screen");
			context.waitForScreen(EditorScreen.class);
			check(call(context, tools, "replay", open).contains("The player is in the replay"), "a replay opens in a replay");
			call(context, tools, "film", "{'name': 'again', 'seconds': 1, 'draft': true, 'force': true, 'replay_start': 1, 'follow': {}, 'keyframes': [{'position': [0, 2, -4]}]}");
			check(workspace.project().shots().getFirst().effects().moment() == 1, "the shot shows the replay");
			context.takeScreenshot("replay");
			context.runOnClient(minecraft -> {
				minecraft.disconnectWithProgressScreen();
				minecraft.gui.setScreen(new TitleScreen());
			});
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}

	private static int count(Replays replays) {
		try {
			return replays.names().size();
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}

	private static void press(ClientGameTestContext context, String key) {
		context.getInput().pressKey(InputConstants.getKey("key.keyboard." + key));
		context.waitTick();
	}
}
