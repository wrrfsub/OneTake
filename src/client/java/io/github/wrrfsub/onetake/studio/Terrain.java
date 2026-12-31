package io.github.wrrfsub.onetake.studio;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.world.level.ChunkPos;

import io.github.wrrfsub.onetake.replay.ReplayWorld;

final class Terrain {
	private Terrain() {
	}

	/** Chunks the player should see, but which the server hasn't sent. */
	static int missingChunks(Minecraft minecraft) {
		if (ReplayWorld.current().isPresent()) {
			return 0;
		}

		ClientChunkCache chunks = minecraft.level.getChunkSource();
		ChunkPos center = minecraft.player.chunkPosition();
		int distance = minecraft.options.getEffectiveRenderDistance();
		int missing = 0;

		for (int x = center.x() - distance; x <= center.x() + distance; x++) {
			for (int z = center.z() - distance; z <= center.z() + distance; z++) {
				if (ChunkTrackingView.isInViewDistance(center.x(), center.z(), distance, x, z) && !chunks.hasChunk(x, z)) {
					missing++;
				}
			}
		}

		return missing;
	}

	/** Whether everything the camera has asked for so far is ready to be drawn. */
	static boolean isBuilt(Minecraft minecraft) {
		return minecraft.levelRenderer.hasRenderedAllSections();
	}
}
