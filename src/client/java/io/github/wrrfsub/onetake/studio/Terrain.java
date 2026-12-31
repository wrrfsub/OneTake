package io.github.wrrfsub.onetake.studio;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.world.level.ChunkPos;

final class Terrain {
	private Terrain() {
	}

	/** Whether the server has sent every chunk the player can see. */
	static boolean isLoaded(Minecraft minecraft) {
		ClientChunkCache chunks = minecraft.level.getChunkSource();
		ChunkPos center = minecraft.player.chunkPosition();
		int distance = minecraft.options.getEffectiveRenderDistance();

		for (int x = center.x() - distance; x <= center.x() + distance; x++) {
			for (int z = center.z() - distance; z <= center.z() + distance; z++) {
				if (ChunkTrackingView.isInViewDistance(center.x(), center.z(), distance, x, z) && !chunks.hasChunk(x, z)) {
					return false;
				}
			}
		}

		return true;
	}

	/** Whether everything the camera has asked for so far is ready to be drawn. */
	static boolean isBuilt(Minecraft minecraft) {
		return minecraft.levelRenderer.hasRenderedAllSections();
	}
}
