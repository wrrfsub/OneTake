package io.github.wrrfsub.onetake;

import java.io.IOException;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;

final class OneTakeCommand {
	@FunctionalInterface
	private interface Action {
		void run(FabricClientCommandSource source) throws IOException;
	}

	private OneTakeCommand() {
	}

	static void register(CommandDispatcher<FabricClientCommandSource> dispatcher, Connection connection, ReplayControls replays,
			Runnable openEditor) {
		dispatcher.register(ClientCommands.literal("onetake")
				.executes(context -> execute(context.getSource(), source -> openEditor.run()))
				.then(ClientCommands.literal("connect")
						.executes(context -> execute(context.getSource(), source -> connect(source, connection))))
				.then(ClientCommands.literal("replay")
						.then(ClientCommands.argument("name", StringArgumentType.word())
								.suggests((context, builder) -> SharedSuggestionProvider.suggest(replays.names(), builder))
								.executes(context -> execute(context.getSource(), source -> replays.open(StringArgumentType.getString(context, "name"))))))
				.then(ClientCommands.literal("off")
						.executes(context -> execute(context.getSource(), source -> disconnect(source, connection)))));
	}

	private static void connect(FabricClientCommandSource source, Connection connection) throws IOException {
		connection.enable();
		String settings = connection.appSettings();
		source.getClient().keyboardHandler.setClipboard(connection.claudeCommand());
		source.sendFeedback(Component.translatable("onetake.command.copied"));
		source.sendFeedback(Component.translatable("onetake.command.other_apps").withStyle(style -> style
				.withUnderlined(true)
				.withClickEvent(new ClickEvent.CopyToClipboard(settings))));
	}

	private static void disconnect(FabricClientCommandSource source, Connection connection) throws IOException {
		connection.disable();
		source.sendFeedback(Component.translatable("onetake.command.off"));
	}

	private static int execute(FabricClientCommandSource source, Action action) {
		try {
			action.run(source);
			return 1;
		} catch (IOException e) {
			source.sendError(Component.translatable("onetake.command.failed", String.valueOf(e.getMessage())));
			return 0;
		}
	}
}
