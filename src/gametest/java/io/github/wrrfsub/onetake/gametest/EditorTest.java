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
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

import io.github.wrrfsub.onetake.editor.EditorScreen;
import io.github.wrrfsub.onetake.project.Json;
import io.github.wrrfsub.onetake.project.Key;
import io.github.wrrfsub.onetake.project.Project;
import io.github.wrrfsub.onetake.project.Shot;

/** Makes a video in the editor with the keyboard and mouse, the way a player does it. */
public final class EditorTest implements FabricClientGameTest {
	private static final int TIMEOUT_TICKS = 20 * 120;
	private static final int FLY_TICKS = 20;
	private static final int REST_TICKS = 160;
	private static final int TEXT_ROW = 36;
	private static final int SHOT_ROW = 75;
	private static final int TIMELINE_LEFT = 108;
	private static final int TIMELINE_MARGIN = 12;

	private final Path folder = FabricLoader.getInstance().getGameDir().resolve("onetake");

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			FilmingTest.letServerFollow(world);
			world.getConnection().waitForChunksRender();
			long videos = count("videos");

			context.getInput().resizeWindow(1600, 900);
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

			tryTimeline(context);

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

	/** Starts with one shot of four seconds, and ends with one of three. */
	private void tryTimeline(ClientGameTestContext context) {
		drag(context, onTimeline(context, 4, 6, SHOT_ROW, -4), onTimeline(context, 3, 6, SHOT_ROW, 0));
		check(Math.abs(shots().getFirst().seconds() - 3) < 0.1, "a shot gets shorter when its end is dragged, but it lasts " + shots().getFirst().seconds());

		double[] text = onTimeline(context, 1, 6, TEXT_ROW, 0);
		click(context, text, "left");
		context.waitTicks(2);
		context.getInput().typeChars("Hello");
		press(context, "escape");
		check("Hello".equals(shots().getFirst().effects().text().title()), "a click above a shot lets the player write its title");

		press(context, "m");
		pressWithControl(context, "d");
		check(shots().size() == 2, "the shot is there twice");
		String copy = shots().getLast().name();
		context.waitTicks(REST_TICKS);
		context.takeScreenshot("editor-timeline");

		double length = 6 * 1.08;
		drag(context, onTimeline(context, 4.5, length, SHOT_ROW, 0), onTimeline(context, 0.5, length, SHOT_ROW, 0));
		check(shots().getFirst().name().equals(copy), "a shot can be dragged in front of another one");
		click(context, onTimeline(context, 1, length, SHOT_ROW, 0), "right");
		context.takeScreenshot("editor-menu");
		press(context, "escape");
		press(context, "delete");
		check(shots().size() == 1, "the selected shot is deleted");
	}

	/** @param length how many seconds the timeline shows */
	private static double[] onTimeline(ClientGameTestContext context, double second, double length, int down, int right) {
		return context.computeOnClient(minecraft -> {
			double scale = minecraft.getWindow().getGuiScale();
			var timeline = find(minecraft, "onetake.editor.timeline").getRectangle();
			double width = timeline.width() - TIMELINE_LEFT - TIMELINE_MARGIN;
			return new double[] {(timeline.left() + TIMELINE_LEFT + second / length * width + right) * scale, (timeline.top() + down) * scale};
		});
	}

	private static void drag(ClientGameTestContext context, double[] from, double[] to) {
		int button = InputConstants.getKey("key.mouse.left").getValue();
		context.getInput().setCursorPos(from[0], from[1]);
		context.waitTicks(2);
		context.getInput().holdMouse(button);
		context.waitTick();

		for (int i = 1; i <= 10; i++) {
			context.getInput().setCursorPos(from[0] + (to[0] - from[0]) * i / 10, from[1] + (to[1] - from[1]) * i / 10);
			context.waitTick();
		}

		context.getInput().releaseMouse(button);
		context.waitTick();
	}

	private static AbstractWidget find(Minecraft minecraft, String label) {
		String text = Component.translatable(label).getString();
		return minecraft.gui.screen().children().stream()
				.filter(child -> child instanceof AbstractWidget widget && widget.visible && widget.getMessage().getString().equals(text))
				.map(AbstractWidget.class::cast).findFirst().orElseThrow();
	}

	private static void click(ClientGameTestContext context, String label) {
		click(context, context.computeOnClient(minecraft -> {
			double scale = minecraft.getWindow().getGuiScale();
			var button = find(minecraft, label).getRectangle();
			return new double[] {(button.left() + button.width() / 2.0) * scale, (button.top() + button.height() / 2.0) * scale};
		}), "left");
	}

	private static void click(ClientGameTestContext context, double[] place, String button) {
		context.getInput().setCursorPos(place[0], place[1]);
		context.waitTicks(2);
		context.getInput().pressMouse(InputConstants.getKey("key.mouse." + button).getValue());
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
		return shots().getFirst().keys();
	}

	private List<Shot> shots() {
		try (var files = Files.list(folder.resolve("projects"))) {
			Path newest = files.filter(file -> file.toString().endsWith(".json"))
					.max((a, b) -> Long.compare(a.toFile().lastModified(), b.toFile().lastModified())).orElseThrow();
			return Json.GSON.fromJson(Files.readString(newest), Project.class).shots();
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
