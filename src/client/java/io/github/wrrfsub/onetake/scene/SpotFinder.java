package io.github.wrrfsub.onetake.scene;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Looks for buildings, towers and peaks in the loaded world. */
public final class SpotFinder {
	private static final int CELL = 8;
	private static final int BLOCKS_IN_BUILT_CELL = 6;
	private static final int BLOCKS_IN_BUILDING = 40;
	private static final int DEEPEST_CELLAR = 16;
	private static final int PEAK_RADIUS = 24;
	private static final int PEAK_RISE = 12;
	private static final int PEAK_DEPTH = 16;
	private static final double APART = 24;
	private static final List<String> BUILDING_WORDS = List.of(
			"planks", "bricks", "stairs", "slab", "wall", "fence", "door", "glass", "wool", "carpet", "concrete", "quartz", "polished",
			"smooth", "chiseled", "cut_", "lantern", "lamp", "banner", "sign", "bed", "bookshelf", "copper_block", "iron_block",
			"gold_block", "diamond_block", "emerald_block");
	private static final List<String> NATURAL_EXCEPTIONS = List.of("bedrock", "smooth_basalt", "wall_fan");

	private record Cell(int x, int z) {
	}

	private static final class Pile {
		private final Map<Block, Integer> blocks = new HashMap<>();
		private AABB box;
		private int count;

		private void add(Block block, BlockPos pos) {
			blocks.merge(block, 1, Integer::sum);
			AABB cube = new AABB(pos);
			box = box == null ? cube : box.minmax(cube);
			count++;
		}

		private void add(Pile other) {
			other.blocks.forEach((block, amount) -> blocks.merge(block, amount, Integer::sum));
			box = box == null ? other.box : box.minmax(other.box);
			count += other.count;
		}

		private Spot toSpot() {
			String materials = blocks.entrySet().stream()
					.sorted(Comparator.comparingInt(entry -> -entry.getValue()))
					.limit(3)
					.map(entry -> PathInspector.name(entry.getKey().defaultBlockState()))
					.collect(Collectors.joining(", "));
			return new Spot(String.format(Locale.ROOT, "Something built, %.0f x %.0f blocks and %.0f high, mostly %s",
					box.getXsize(), box.getZsize(), box.getYsize(), materials), box);
		}
	}

	private final Level level;
	private final Map<Block, Boolean> built = new HashMap<>();
	private final Map<Cell, Pile> cells = new HashMap<>();
	private final Map<Cell, BlockPos> tops = new HashMap<>();

	/** @param radius in chunks */
	public SpotFinder(Level level, BlockPos center, int radius) {
		this.level = level;
		int chunkX = SectionPos.blockToSectionCoord(center.getX());
		int chunkZ = SectionPos.blockToSectionCoord(center.getZ());

		for (int x = chunkX - radius; x <= chunkX + radius; x++) {
			for (int z = chunkZ - radius; z <= chunkZ + radius; z++) {
				if (level.getChunkSource().hasChunk(x, z)) {
					scan(level.getChunk(x, z));
				}
			}
		}
	}

	/** The biggest buildings first, then the peaks that stand out most. */
	public List<Spot> find(int max) {
		List<Spot> candidates = new ArrayList<>(buildings());
		candidates.addAll(peaks());
		List<Spot> spots = new ArrayList<>();

		for (Spot candidate : candidates) {
			if (spots.size() < max && spots.stream().noneMatch(spot -> isClose(spot, candidate))) {
				spots.add(candidate);
			}
		}

		return spots;
	}

	private static boolean isClose(Spot a, Spot b) {
		return a.box().getCenter().distanceTo(b.box().getCenter()) < APART;
	}

	private void scan(LevelChunk chunk) {
		LevelChunkSection[] sections = chunk.getSections();

		for (int i = 0; i < sections.length; i++) {
			if (!sections[i].hasOnlyAir() && sections[i].maybeHas(this::isBuilt)) {
				scan(chunk, sections[i], SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i)));
			}
		}

		for (int x = 0; x < SectionPos.SECTION_SIZE; x++) {
			for (int z = 0; z < SectionPos.SECTION_SIZE; z++) {
				BlockPos top = ground(chunk, x, z);
				tops.merge(cell(top), top, (a, b) -> a.getY() >= b.getY() ? a : b);
			}
		}
	}

	/** The first block above the ground, below trees. */
	private static BlockPos ground(LevelChunk chunk, int x, int z) {
		BlockPos.MutableBlockPos pos = chunk.getPos().getBlockAt(x, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), z).mutable();
		BlockState state = chunk.getBlockState(pos);

		while (pos.getY() > chunk.getMinY() && (state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES) || state.canBeReplaced())
				&& state.getFluidState().isEmpty()) {
			pos.move(Direction.DOWN);
			state = chunk.getBlockState(pos);
		}

		return pos.above();
	}

	private void scan(LevelChunk chunk, LevelChunkSection section, int bottom) {
		for (BlockPos inside : BlockPos.betweenClosed(0, 0, 0, 15, 15, 15)) {
			BlockState state = section.getBlockState(inside.getX(), inside.getY(), inside.getZ());
			int y = bottom + inside.getY();

			if (isBuilt(state) && y >= chunk.getHeight(Heightmap.Types.WORLD_SURFACE, inside.getX(), inside.getZ()) - DEEPEST_CELLAR) {
				BlockPos pos = chunk.getPos().getBlockAt(inside.getX(), y, inside.getZ());
				cells.computeIfAbsent(cell(pos), cell -> new Pile()).add(state.getBlock(), pos);
			}
		}
	}

	private static Cell cell(BlockPos pos) {
		return new Cell(Math.floorDiv(pos.getX(), CELL), Math.floorDiv(pos.getZ(), CELL));
	}

	private boolean isBuilt(BlockState state) {
		return built.computeIfAbsent(state.getBlock(), block -> {
			String name = BuiltInRegistries.BLOCK.getKey(block).getPath();
			return BUILDING_WORDS.stream().anyMatch(name::contains) && NATURAL_EXCEPTIONS.stream().noneMatch(name::contains);
		});
	}

	private List<Spot> buildings() {
		cells.values().removeIf(pile -> pile.count < BLOCKS_IN_BUILT_CELL);
		List<Pile> buildings = new ArrayList<>();

		while (!cells.isEmpty()) {
			Pile building = new Pile();
			Deque<Cell> open = new ArrayDeque<>(List.of(cells.keySet().iterator().next()));

			while (!open.isEmpty()) {
				Cell cell = open.pop();
				Pile pile = cells.remove(cell);

				if (pile != null) {
					building.add(pile);
					neighbours(cell, 1).forEach(open::push);
				}
			}

			buildings.add(building);
		}

		return buildings.stream()
				.filter(building -> building.count >= BLOCKS_IN_BUILDING)
				.sorted(Comparator.comparingInt(building -> -building.count))
				.map(Pile::toSpot)
				.toList();
	}

	private List<Spot> peaks() {
		record Peak(BlockPos top, int rise) {
		}

		List<Peak> peaks = new ArrayList<>();

		tops.forEach((cell, top) -> {
			List<BlockPos> around = neighbours(cell, PEAK_RADIUS / CELL).stream().filter(tops::containsKey).map(tops::get).toList();
			int rise = top.getY() - (int) around.stream().mapToInt(BlockPos::getY).average().orElse(top.getY());

			if (rise >= PEAK_RISE && around.stream().allMatch(other -> other.getY() <= top.getY())) {
				peaks.add(new Peak(top, rise));
			}
		});

		return peaks.stream()
				.sorted(Comparator.comparingInt(peak -> -peak.rise()))
				.map(peak -> new Spot("A peak or tower, " + peak.rise() + " blocks higher than the land around, top is "
						+ PathInspector.name(level.getBlockState(peak.top().below())),
						AABB.ofSize(Vec3.atBottomCenterOf(peak.top()), PEAK_DEPTH, 0, PEAK_DEPTH).expandTowards(0, -PEAK_DEPTH, 0)))
				.toList();
	}

	private static List<Cell> neighbours(Cell cell, int distance) {
		List<Cell> neighbours = new ArrayList<>();

		for (int x = -distance; x <= distance; x++) {
			for (int z = -distance; z <= distance; z++) {
				if (x != 0 || z != 0) {
					neighbours.add(new Cell(cell.x() + x, cell.z() + z));
				}
			}
		}

		return neighbours;
	}
}
