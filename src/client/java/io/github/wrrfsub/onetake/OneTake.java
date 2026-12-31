package io.github.wrrfsub.onetake;

import java.io.IOException;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class OneTake implements ClientModInitializer {
	private static final Logger LOGGER = LoggerFactory.getLogger("onetake");

	private final Connection connection = new Connection();

	@Override
	public void onInitializeClient() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> OneTakeCommand.register(dispatcher, connection));
		ClientLifecycleEvents.CLIENT_STARTED.register(minecraft -> startIfEnabled());
		ClientLifecycleEvents.CLIENT_STOPPING.register(minecraft -> connection.stop());
	}

	private void startIfEnabled() {
		try {
			connection.startIfEnabled();
		} catch (IOException e) {
			LOGGER.error("OneTake couldn't start", e);
		}
	}
}
