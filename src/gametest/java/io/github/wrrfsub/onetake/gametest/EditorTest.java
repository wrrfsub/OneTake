package io.github.wrrfsub.onetake.gametest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

import io.github.wrrfsub.onetake.editor.EditorScreen;
import io.github.wrrfsub.onetake.project.Json;
import io.github.wrrfsub.onetake.project.Key;
import io.github.wrrfsub.onetake.project.Project;

/** Makes a video in the editor with the keyboard and mouse, the way a player does it. */
public final class EditorTest implements FabricClientGameTest {
	private static final int TIMEOUT_TICKS = 20 * 120;
	private static final int FLY_TICKS = 20;

	private final Path folder = FabricLoader.getInstance().getGameDir().resolve("onetake");

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			FilmingTest.letServerFollow(world);
			world.getConnection().waitForChunksRender();
			long videos = count("videos");

			press(context, "u");
			context.waitForScreen(EditorScreen.class);
			context.takeScreenshot("editor-empty");

			press(context, "k");
			check(keys().size() == 1, "the first keyframe starts a shot");
			context.getInput().holdKeyFor(options -> options.keyDown, FLY_TICKS);
			context.waitTicks(10);
			press(context, "k");
			check(keys().size() == 2, "the second keyframe is in the same shot");
			check(keys().get(0).view().position().distanceTo(keys().get(1).view().position()) > 3, "the camera has flown away");
			context.takeScreenshot("editor-shot");

			pressWithControl(context, "z");
			check(keys().size() == 1, "undo removes the keyframe");
			pressWithControl(context, "y");
			check(keys().size() == 2, "redo brings it back");

			press(context, "home");
			press(context, "space");
			context.waitTicks(FLY_TICKS);
			context.takeScreenshot("editor-playing");
			press(context, "space");

			click(context, "onetake.editor.make_video");
			context.waitFor(minecraft -> count("videos") > videos, TIMEOUT_TICKS);
			check(context.computeOnClient(minecraft -> minecraft.gui.screen() instanceof EditorScreen), "the editor stays open while filming");
			context.takeScreenshot("editor-finished");
			press(context, "escape");
			context.waitFor(minecraft -> minecraft.gui.screen() == null);
		}
	}

	private static void click(ClientGameTestContext context, String label) {
		String text = context.computeOnClient(minecraft -> Component.translatable(label).getString());
		double[] middle = context.computeOnClient(minecraft -> {
			double scale = minecraft.getWindow().getGuiScale();
			return minecraft.gui.screen().children().stream()
					.filter(child -> child instanceof AbstractWidget widget && widget.visible && widget.getMessage().getString().equals(text))
					.map(child -> new double[] {(child.getRectangle().left() + child.getRectangle().width() / 2.0) * scale,
							(child.getRectangle().top() + child.getRectangle().height() / 2.0) * scale})
					.findFirst().orElseThrow();
		});
		context.getInput().setCursorPos(middle[0], middle[1]);
		context.waitTick();
		context.getInput().pressMouse(InputConstants.getKey("key.mouse.left").getValue());
		context.waitTick();
	}

	private static void press(ClientGameTestContext context, String key) {
		context.getInput().pressKey(InputConstants.getKey("key.keyboard." + key));
		context.waitTick();
	}

	/** The test input never tells the game that control is held. */
	private static void pressWithControl(ClientGameTestContext context, String key) {
		int number = InputConstants.getKey("key.keyboard." + key).getValue();
		context.runOnClient(minecraft -> minecraft.gui.screen().keyPressed(new KeyEvent(number, 0, InputConstants.MOD_CONTROL)));
		context.waitTick();
	}

	private List<Key> keys() {
		try (var files = Files.list(folder.resolve("projects"))) {
			Path newest = files.filter(file -> file.toString().endsWith(".json"))
					.max((a, b) -> Long.compare(a.toFile().lastModified(), b.toFile().lastModified())).orElseThrow();
			return Json.GSON.fromJson(Files.readString(newest), Project.class).shots().getFirst().keys();
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}

	private long count(String name) {
		try (var files = Files.list(folder.resolve(name))) {
			return files.filter(file -> file.toString().endsWith(".mp4")).count();
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}

	private static void check(boolean condition, String expectation) {
		if (!condition) {
			throw new AssertionError("Expected that " + expectation);
		}
	}
}
