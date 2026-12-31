package io.github.wrrfsub.onetake;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.github.wrrfsub.onetake.editor.ReplaysScreen;
import io.github.wrrfsub.onetake.replay.ReplayRecorder;
import io.github.wrrfsub.onetake.replay.ReplayWorld;
import io.github.wrrfsub.onetake.replay.Replays;

/** The keys for recording replays, and the sign that shows it. */
final class ReplayControls {
	private static final Logger LOGGER = LoggerFactory.getLogger("onetake");
	private static final int SAVING_SECONDS = 30;
	private static final int TITLE_BUTTON_WIDTH = 70;
	private static final int RED = 0xFFFF3B30;
	private static final int WHITE = 0xFFFFFFFF;

	private final Replays replays;
	private final Connection settings;
	private final KeyMapping record = key("record", "key.keyboard.j");
	private final KeyMapping mark = key("mark", "key.keyboard.n");
	private final ReplayRecorder recorder = ReplayRecorder.get();
	private boolean waitsForWorld;

	/** @param settings knows whether every session is recorded */
	ReplayControls(Replays replays, Connection settings) {
		this.replays = replays;
		this.settings = settings;
	}

	void register() {
		ScreenEvents.AFTER_INIT.register((minecraft, screen, width, height) -> {
			if (screen instanceof TitleScreen) {
				Screens.getWidgets(screen).add(Button.builder(Component.translatable("onetake.replays.title"), button -> show(() -> minecraft.gui.setScreen(screen)))
						.bounds(width - TITLE_BUTTON_WIDTH - 4, 4, TITLE_BUTTON_WIDTH, 20).build());
			}
		});
		ClientTickEvents.START_CLIENT_TICK.register(minecraft -> ReplayWorld.current().ifPresent(ReplayWorld::tick));
		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("onetake", "recording"), (graphics, delta) -> draw(graphics));
		ClientLifecycleEvents.CLIENT_STOPPING.register(minecraft -> {
			if (recorder.isRecording()) {
				recorder.stop().orTimeout(SAVING_SECONDS, TimeUnit.SECONDS).exceptionally(failure -> null).join();
			}
		});
	}

	/** @param close shows what was there before the replays */
	void show(Runnable close) {
		Minecraft.getInstance().gui.setScreen(new ReplaysScreen(close, replays, this::open, settings::recordsAlways, settings::toggleRecordAlways));
	}

	/** Has to be called when the player has joined a world that isn't a replay. */
	void enterWorld() {
		waitsForWorld = settings.recordsAlways();
	}

	private static KeyMapping key(String name, String key) {
		return KeyMappingHelper.registerKeyMapping(new KeyMapping("onetake.key." + name, InputConstants.getKey(key).getValue(), KeyMapping.Category.MISC));
	}

	private void tick(Minecraft minecraft) {
		recorder.tick().ifPresent(failure -> {
			LOGGER.error("OneTake can't record any more", failure);
			stop(minecraft);
		});

		if (recorder.isRecording() && minecraft.level == null) {
			stop(minecraft);
		}

		// A replay that starts before there is ground would never finish loading.
		if (waitsForWorld && minecraft.player != null && !(minecraft.gui.screen() instanceof LevelLoadingScreen)) {
			waitsForWorld = false;

			if (!recorder.isRecording()) {
				toggle(minecraft);
			}
		}

		while (record.consumeClick()) {
			toggle(minecraft);
		}

		while (mark.consumeClick()) {
			if (recorder.isRecording()) {
				recorder.mark();
				minecraft.player.sendOverlayMessage(Component.translatable("onetake.replay.marked"));
			}
		}
	}

	private void toggle(Minecraft minecraft) {
		if (recorder.isRecording()) {
			stop(minecraft);
			return;
		}

		try {
			boolean started = recorder.start(replays.folder(), OneTake.worldName(minecraft));
			minecraft.player.sendOverlayMessage(started
					? Component.translatable("onetake.replay.started", record.getTranslatedKeyMessage(), mark.getTranslatedKeyMessage())
					: Component.translatable("onetake.replay.not_here"));
		} catch (IOException e) {
			LOGGER.error("OneTake can't record", e);
			minecraft.player.sendOverlayMessage(Component.translatable("onetake.replay.failed", String.valueOf(e.getMessage())));
		}
	}

	private void stop(Minecraft minecraft) {
		String name = recorder.name();
		recorder.stop().whenCompleteAsync((file, failure) -> {
			if (failure != null) {
				LOGGER.error("OneTake can't save the replay", failure);
			}

			if (minecraft.player != null) {
				minecraft.player.sendSystemMessage(failure != null
						? Component.translatable("onetake.replay.failed", String.valueOf(failure.getMessage()))
						: Component.translatable("onetake.replay.saved", Component.translatable("onetake.replay.open").withStyle(style -> style
								.withUnderlined(true)
								.withClickEvent(new ClickEvent.RunCommand("/onetake replay " + name)))));
			}
		}, minecraft);
	}

	/** Opens a replay, or tells the player why that doesn't work. */
	void open(String name) {
		Minecraft minecraft = Minecraft.getInstance();
		replays.open(name).whenCompleteAsync((world, failure) -> {
			if (failure == null) {
				return;
			}

			LOGGER.error("OneTake can't open the replay {}", name, failure);

			if (minecraft.player != null) {
				String reason = String.valueOf((failure.getCause() == null ? failure : failure.getCause()).getMessage());
				minecraft.player.sendSystemMessage(Component.translatable("onetake.replay.failed", reason));
			} else {
				minecraft.gui.setScreen(new TitleScreen());
			}
		}, minecraft);
	}

	List<String> names() {
		try {
			return replays.names();
		} catch (IOException e) {
			LOGGER.warn("OneTake can't list the replays", e);
			return List.of();
		}
	}

	private void draw(GuiGraphicsExtractor graphics) {
		if (!recorder.isRecording()) {
			return;
		}

		int seconds = (int) recorder.seconds();
		String time = String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);

		if (seconds % 2 == 0) {
			graphics.fill(7, 21, 11, 27, RED);
			graphics.fill(6, 22, 12, 26, RED);
		}

		graphics.text(Minecraft.getInstance().font, time, 16, 20, WHITE, true);
	}
}
