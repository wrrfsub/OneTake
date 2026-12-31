package io.github.wrrfsub.onetake.scene;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.StringJoiner;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

/** The loaded world around a place, seen from above, with north up. */
public final class WorldMap {
	private static final int GRID = 32;
	private static final int PICTURE_SIZE = 768;
	private static final int MARKER_SIZE = 8;
	private static final int VIEW_ABOVE_PLAYER = 8;
	private static final Color GRID_COLOR = new Color(255, 255, 255, 90);

	private final Level level;
	private final BlockPos center;
	private final int left;
	private final int top;
	private final int size;

	/** @param radius in chunks */
	public WorldMap(Level level, BlockPos center, int radius) {
		this.level = level;
		this.center = center;
		this.left = SectionPos.sectionToBlockCoord(SectionPos.blockToSectionCoord(center.getX()) - radius);
		this.top = SectionPos.sectionToBlockCoord(SectionPos.blockToSectionCoord(center.getZ()) - radius);
		this.size = SectionPos.sectionToBlockCoord(2 * radius);
	}

	public String area() {
		return "x " + left + " to " + (left + size) + ", z " + top + " to " + (top + size);
	}

	public BufferedImage draw() {
		int scale = Math.max(1, PICTURE_SIZE / size);
		BufferedImage picture = new BufferedImage(size * scale, size * scale, BufferedImage.TYPE_INT_RGB);
		Graphics2D graphics = picture.createGraphics();
		graphics.drawImage(blocks(), 0, 0, size * scale, size * scale, null);
		graphics.setColor(GRID_COLOR);

		for (int line = GRID * scale; line < size * scale; line += GRID * scale) {
			graphics.drawLine(line, 0, line, size * scale);
			graphics.drawLine(0, line, size * scale, line);
		}

		graphics.setColor(Color.RED);
		graphics.fillRect((center.getX() - left) * scale - MARKER_SIZE / 2, (center.getZ() - top) * scale - MARKER_SIZE / 2, MARKER_SIZE, MARKER_SIZE);
		graphics.dispose();
		return picture;
	}

	/** Heights of the surface as a table, with a row for each z and a column for each x. */
	public String heights() {
		StringJoiner table = new StringJoiner("\n");
		StringJoiner header = new StringJoiner(" ", "z\\x ", "");

		for (int x = GRID / 2; x < size; x += GRID) {
			header.add(String.valueOf(left + x));
		}

		table.add(header.toString());

		for (int z = GRID / 2; z < size; z += GRID) {
			StringJoiner row = new StringJoiner(" ", (top + z) + ": ", "");

			for (int x = GRID / 2; x < size; x += GRID) {
				row.add(isLoaded(left + x, top + z) ? String.valueOf(surface(left + x, top + z)) : "-");
			}

			table.add(row.toString());
		}

		return table.toString();
	}

	private BufferedImage blocks() {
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

	private boolean isLoaded(int x, int z) {
		return level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z));
	}

	/** Below a roof, like in the Nether, the surface is the first ground under the height of the player. */
	private int surface(int x, int z) {
		if (level.dimensionType().hasCeiling()) {
			BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, center.getY() + VIEW_ABOVE_PLAYER, z);

			while (level.getBlockState(pos).isAir() && pos.getY() > level.getMinY()) {
				pos.move(Direction.DOWN);
			}

			return pos.getY();
		}

		return level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
	}

	private int color(int x, int z) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, surface(x, z), z);
		MapColor color = level.getBlockState(pos).getMapColor(level, pos);

		while (color == MapColor.NONE && pos.getY() > level.getMinY()) {
			pos.move(Direction.DOWN);
			color = level.getBlockState(pos).getMapColor(level, pos);
		}

		int north = isLoaded(x, z - 1) ? surface(x, z - 1) : pos.getY();
		MapColor.Brightness brightness = pos.getY() > north ? MapColor.Brightness.HIGH
				: pos.getY() < north ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL;
		return color.calculateARGBColor(brightness);
	}
}
