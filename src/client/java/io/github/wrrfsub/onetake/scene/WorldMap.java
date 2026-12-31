package io.github.wrrfsub.onetake.scene;

import java.awt.image.BufferedImage;
import java.util.StringJoiner;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

/** The loaded world around a place, seen from above. North is up and one pixel is one block. */
public final class WorldMap {
	private static final int HEIGHT_STEP = 32;

	private final Level level;
	private final int left;
	private final int top;
	private final int size;

	/** @param radius in chunks */
	public WorldMap(Level level, BlockPos center, int radius) {
		this.level = level;
		this.left = SectionPos.sectionToBlockCoord(SectionPos.blockToSectionCoord(center.getX()) - radius);
		this.top = SectionPos.sectionToBlockCoord(SectionPos.blockToSectionCoord(center.getZ()) - radius);
		this.size = SectionPos.sectionToBlockCoord(2 * radius + 1);
	}

	public String area() {
		return "x " + left + " to " + (left + size) + ", z " + top + " to " + (top + size);
	}

	public BufferedImage draw() {
		BufferedImage picture = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);

		for (int x = 0; x < size; x++) {
			for (int z = 0; z < size; z++) {
				if (isLoaded(left + x, top + z)) {
					picture.setRGB(x, z, color(left + x, top + z));
				}
			}
		}

		return picture;
	}

	/** Heights of the surface as a table, with a row for each z and a column for each x. */
	public String heights() {
		StringJoiner table = new StringJoiner("\n");
		StringJoiner header = new StringJoiner(" ", "z\\x ", "");

		for (int x = HEIGHT_STEP / 2; x < size; x += HEIGHT_STEP) {
			header.add(String.valueOf(left + x));
		}

		table.add(header.toString());

		for (int z = HEIGHT_STEP / 2; z < size; z += HEIGHT_STEP) {
			StringJoiner row = new StringJoiner(" ", (top + z) + ": ", "");

			for (int x = HEIGHT_STEP / 2; x < size; x += HEIGHT_STEP) {
				row.add(isLoaded(left + x, top + z) ? String.valueOf(surface(left + x, top + z)) : "-");
			}

			table.add(row.toString());
		}

		return table.toString();
	}

	private boolean isLoaded(int x, int z) {
		return level.hasChunk(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z));
	}

	private int surface(int x, int z) {
		return level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
	}

	private int color(int x, int z) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, surface(x, z), z);
		MapColor color = level.getBlockState(pos).getMapColor(level, pos);

		while (color == MapColor.NONE && pos.getY() > level.getMinY()) {
			pos.move(0, -1, 0);
			color = level.getBlockState(pos).getMapColor(level, pos);
		}

		int north = isLoaded(x, z - 1) ? surface(x, z - 1) : pos.getY();
		MapColor.Brightness brightness = pos.getY() > north ? MapColor.Brightness.HIGH
				: pos.getY() < north ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL;
		return color.calculateARGBColor(brightness);
	}
}
