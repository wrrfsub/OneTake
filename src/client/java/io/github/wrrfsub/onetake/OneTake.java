package io.github.wrrfsub.onetake;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.github.wrrfsub.onetake.chat.Assistants;
import io.github.wrrfsub.onetake.editor.Editor;
import io.github.wrrfsub.onetake.editor.EditorScreen;
import io.github.wrrfsub.onetake.mcp.McpTool;
import io.github.wrrfsub.onetake.project.Workspace;
import io.github.wrrfsub.onetake.replay.ReplayWorld;
import io.github.wrrfsub.onetake.replay.Replays;
import io.github.wrrfsub.onetake.scene.Permission;
import io.github.wrrfsub.onetake.tool.Jobs;
import io.github.wrrfsub.onetake.tool.Production;
import io.github.wrrfsub.onetake.tool.Tools;
import io.github.wrrfsub.onetake.video.Library;

public final class OneTake implements ClientModInitializer {
	private static final Logger LOGGER = LoggerFactory.getLogger("onetake");

	private Workspace workspace;
	private Editor editor;
	private Connection connection;
	private ReplayControls replayControls;
	private boolean openEditor;

	@Override
	public void onInitializeClient() {
		Library library;

		try {
			library = new Library(FabricLoader.getInstance().getGameDir().resolve("onetake"));
		} catch (IOException e) {
			LOGGER.error("OneTake can't use its folder", e);
			return;
		}

		workspace = new Workspace(library.projects());
		Jobs jobs = new Jobs();
		Production production = new Production(library);
		Replays replays = new Replays(library.replays());
		List<McpTool> tools = Tools.create(library, workspace, production, jobs, replays);
		connection = new Connection(tools);
		Assistants ai = new Assistants(library.root(), Resources.read("chat.md") + Resources.read("guide.md"), connection::startForChat, connection::rememberAssistant);
		replayControls = new ReplayControls(replays, connection);
		editor = new Editor(workspace, library, production, jobs, ai, connection::guest, this::showReplays);

		replayControls.register();
		KeyMapping key = KeyMappingHelper.registerKeyMapping(new KeyMapping("onetake.key.editor",
				InputConstants.getKey("key.keyboard.u").getValue(), KeyMapping.Category.MISC));
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) ->
				OneTakeCommand.register(dispatcher, connection, replayControls, () -> openEditor = true));
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> tick(minecraft, key));
		ClientPlayConnectionEvents.JOIN.register((listener, sender, minecraft) -> minecraft.execute(() -> enterWorld(minecraft)));
		ClientLifecycleEvents.CLIENT_STARTED.register(minecraft -> start(ai));
		ClientLifecycleEvents.CLIENT_STOPPING.register(minecraft -> {
			ai.close();
			connection.stop();
		});
	}

	private void showReplays() {
		replayControls.show(() -> {
			Minecraft.getInstance().gui.setScreen(null);
			openEditor = true;
		});
	}

	private void tick(Minecraft minecraft, KeyMapping key) {
		if (editor.isRecording() && minecraft.player != null && !minecraft.isPaused()) {
			editor.record(minecraft.player, key.getTranslatedKeyMessage());
			openEditor |= !editor.isRecording();
		}

		while (key.consumeClick()) {
			openEditor = true;
		}

		if (openEditor && minecraft.gui.screen() == null) {
			openEditor = false;
			open(minecraft);
		}
	}

	private void open(Minecraft minecraft) {
		if (minecraft.player == null) {
			return;
		}

		if (editor.isRecording()) {
			editor.finishRecording();
		}

		Optional<String> problem = Permission.filmingProblem(minecraft);

		if (problem.isPresent()) {
			minecraft.player.sendSystemMessage(Component.translatable("onetake.editor.not_here"));
		} else {
			minecraft.gui.setScreen(new EditorScreen(editor));
		}
	}

	private void enterWorld(Minecraft minecraft) {
		Optional<ReplayWorld> replay = ReplayWorld.current();
		workspace.open(replay.map(world -> "replay " + world.replay().name()).orElseGet(() -> worldName(minecraft)));
		editor.reset();
		openEditor = replay.isPresent();

		if (replay.isEmpty()) {
			replayControls.enterWorld(minecraft);
		}
	}

	static String worldName(Minecraft minecraft) {
		if (minecraft.getSingleplayerServer() != null) {
			return minecraft.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName().toString();
		}

		return minecraft.getCurrentServer() == null ? "server" : minecraft.getCurrentServer().ip;
	}

	private void start(Assistants ai) {
		try {
			ai.restore(connection.settings().assistant(), connection.settings().model());
			connection.startIfEnabled();
		} catch (IOException e) {
			LOGGER.error("OneTake couldn't start", e);
		}
	}
}
