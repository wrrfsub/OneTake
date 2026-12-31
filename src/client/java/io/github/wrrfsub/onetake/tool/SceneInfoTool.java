package io.github.wrrfsub.onetake.tool;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;

import io.github.wrrfsub.onetake.mcp.ToolResult;
import io.github.wrrfsub.onetake.scene.Creatures;
import io.github.wrrfsub.onetake.scene.WorldMap;
import io.github.wrrfsub.onetake.video.ContactSheet;
import io.github.wrrfsub.onetake.video.Library;
import io.github.wrrfsub.onetake.video.Take;

final class SceneInfoTool extends RecordTool<SceneInfoTool.Input> {
	private static final double DEFAULT_RADIUS = 8;
	private static final long TICKS_PER_DAY = 24_000;

	record Input(Double radius) {
	}

	private record Scene(String description, BufferedImage map) {
	}

	private final Library library;

	SceneInfoTool(Library library) {
		super("scene_info", Input.class);
		this.library = library;
	}

	@Override
	ToolResult call(Input input) throws Exception {
		int radius = (int) Arguments.number("radius", input.radius(), 2, 16, DEFAULT_RADIUS);
		Scene scene = Game.callWithCamera(() -> look(Minecraft.getInstance(), radius));
		return ToolResult.text(scene.description() + "\n\n" + files()).withJpeg(ContactSheet.jpeg(List.of(scene.map())));
	}

	private static Scene look(Minecraft minecraft, int radius) {
		ClientLevel level = minecraft.level;
		LocalPlayer player = minecraft.player;
		BlockPos position = player.blockPosition();
		WorldMap map = new WorldMap(level, position, radius);

		String description = String.format(Locale.ROOT, """
				World: %s, %s
				Player: at %d %d %d, yaw %.0f, pitch %.0f, %s mode
				Time of day: %s
				Weather: %s
				View distance: %d chunks. Only chunks this close to the player are loaded.
				Creatures: %s

				The map shows %s from above. North is up, the red square is the player, black is not loaded.
				Each square of its grid is 32 blocks wide and belongs to one entry of this table of surface heights:
				%s""",
				level.dimension().identifier(), minecraft.hasSingleplayerServer() ? "singleplayer" : "on a server",
				position.getX(), position.getY(), position.getZ(), player.getYRot() % 360, player.getXRot(),
				minecraft.gameMode.getPlayerMode().getName(),
				timeOfDay(level),
				level.isThundering() ? "thunder" : level.isRaining() ? "rain" : "clear",
				minecraft.options.getEffectiveRenderDistance(),
				Creatures.describe(level, player),
				map.area(),
				map.heights());
		return new Scene(description, map.draw());
	}

	private static String timeOfDay(ClientLevel level) {
		return level.dimensionType().defaultClock()
				.map(clock -> String.valueOf(level.clockManager().getInstance(clock).totalTicks() % TICKS_PER_DAY))
				.orElse("always the same here");
	}

	private String files() throws IOException {
		StringJoiner takes = new StringJoiner(", ");

		for (Take take : library.allTakes()) {
			takes.add(String.format(Locale.ROOT, "%s (%.1f s)", take.name(), take.seconds()));
		}

		return "Takes: " + orNone(takes.toString())
				+ "\nMusic and pictures in " + library.media() + ": " + orNone(String.join(", ", library.allMedia()));
	}

	private static String orNone(String list) {
		return list.isEmpty() ? "none" : list;
	}
}
