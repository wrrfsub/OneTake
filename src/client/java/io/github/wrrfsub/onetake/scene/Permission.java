package io.github.wrrfsub.onetake.scene;

import java.util.Optional;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.permissions.Permissions;

import io.github.wrrfsub.onetake.replay.ReplayWorld;

/** Keeps the free camera from being used to spy on servers. */
public final class Permission {
	private Permission() {
	}

	/** @return why filming isn't allowed here, or empty if it is */
	public static Optional<String> filmingProblem(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;

		if (player == null || minecraft.level == null) {
			return Optional.of("The player isn't in a world. Ask them to join one.");
		}

		if (minecraft.hasSingleplayerServer() || ReplayWorld.current().isPresent() || player.isCreative() || player.isSpectator() || isOperator(player)) {
			return Optional.empty();
		}

		return Optional.of("On servers, OneTake only films for operators and for players in creative or spectator mode, "
				+ "so nobody can use the free camera to cheat. Tell the player.");
	}

	public static boolean isOperator(LocalPlayer player) {
		return player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
	}
}
