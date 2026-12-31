package io.github.wrrfsub.onetake.tool;

import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.phys.Vec3;

import io.github.wrrfsub.onetake.camera.CameraPose;
import io.github.wrrfsub.onetake.mcp.ToolException;
import io.github.wrrfsub.onetake.mcp.ToolResult;
import io.github.wrrfsub.onetake.project.Weather;
import io.github.wrrfsub.onetake.scene.Permission;
import io.github.wrrfsub.onetake.video.ContactSheet;

final class GoToTool extends RecordTool<GoToTool.Input> {
	private static final int WARM_UP_FRAMES = 90;
	private static final double CLOSE_ENOUGH = 8;

	record Input(List<Double> position) {
	}

	private final Jobs jobs;

	GoToTool(Jobs jobs) {
		super("go_to", Input.class);
		this.jobs = jobs;
	}

	@Override
	ToolResult call(Input input) throws Exception {
		Vec3 position = Arguments.position("position", input.position());
		return jobs.run(() -> "moving the player and loading the world there", () -> go(position));
	}

	private static ToolResult go(Vec3 position) throws Exception {
		CameraPose view = Game.callWithCamera(() -> {
			Minecraft minecraft = Minecraft.getInstance();
			LocalPlayer player = minecraft.player;
			CameraPose eyes = new CameraPose(position.add(0, player.getEyeHeight(), 0), player.getYRot(), player.getXRot(), 70);
			teleport(minecraft, player, position);
			return eyes;
		});

		Snapshots snapshots = Snapshots.take(List.of(view), List.of(), OptionalDouble.empty(), false, Weather.CLEAR, WARM_UP_FRAMES);
		Vec3 reached = Game.callWithCamera(() -> Minecraft.getInstance().player.position());

		if (reached.distanceTo(position) > CLOSE_ENOUGH) {
			throw new ToolException("The server didn't let the player go there. Ask them to fly there.");
		}

		return ToolResult.text("The player is there now. "
				+ (snapshots.terrainMissing() ? "Some of the world around didn't load, look at the map in scene_info." : "The world around is loaded.")
				+ " This is what they see.").withJpeg(ContactSheet.jpeg(snapshots.pictures()));
	}

	private static void teleport(Minecraft minecraft, LocalPlayer player, Vec3 position) {
		if (!player.isCreative() && !player.isSpectator()) {
			throw new ToolException("The player could get hurt, because they aren't in creative or spectator mode. "
					+ "Ask them to change the mode or to walk there.");
		}

		IntegratedServer server = minecraft.getSingleplayerServer();

		if (server == null && !Permission.isOperator(player)) {
			throw new ToolException("Only operators can teleport on this server. Ask the player to fly there.");
		}

		player.getAbilities().flying = true;
		player.onUpdateAbilities();

		if (server != null) {
			server.execute(() -> server.getPlayerList().getPlayer(player.getUUID()).teleportTo(position.x, position.y, position.z));
		} else {
			boolean hasPlugins = player.connection.getCommands().getRoot().getChild("minecraft:tp") != null;
			player.connection.sendCommand(String.format(Locale.ROOT, "%s @s %.2f %.2f %.2f",
					hasPlugins ? "minecraft:tp" : "tp", position.x, position.y, position.z));
		}
	}
}
