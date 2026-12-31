package io.github.wrrfsub.onetake.scene;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import io.github.wrrfsub.onetake.camera.CameraPose;

/** Finds problems with a camera move before it's filmed. */
public final class PathInspector {
	private static final double CAMERA_SIZE = 0.3;
	private static final double MAX_BLOCKS_PER_SECOND = 45;
	private static final double MAX_DEGREES_PER_SECOND = 110;
	private static final Set<Block> INVISIBLE = Set.of(Blocks.BARRIER, Blocks.LIGHT, Blocks.STRUCTURE_VOID);

	private final Level level;

	public PathInspector(Level level) {
		this.level = level;
	}

	/** @return problems in plain words, empty if the path is fine */
	public List<String> inspect(List<CameraPose> poses, int fps) {
		List<String> problems = new ArrayList<>();

		for (int i = 0; i < poses.size(); i++) {
			String first = obstacle(poses.get(i).position());

			if (first == null) {
				continue;
			}

			int start = i;

			while (i + 1 < poses.size() && obstacle(poses.get(i + 1).position()) != null) {
				i++;
			}

			problems.add(String.format(Locale.ROOT, "From %.1f to %.1f s the camera hits something. First it %s.",
					(double) start / fps, (double) i / fps, first));
		}

		checkMotion(poses, fps, problems);
		return problems;
	}

	/** @return what is wrong with this place, to be read after "the camera", or null */
	public String obstacle(Vec3 position) {
		BlockPos block = BlockPos.containing(position);

		if (!level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(block.getX()), SectionPos.blockToSectionCoord(block.getZ()))) {
			return "is outside of the loaded world at " + format(block);
		}

		AABB camera = AABB.ofSize(position, CAMERA_SIZE, CAMERA_SIZE, CAMERA_SIZE);
		VoxelShape cameraShape = Shapes.create(camera);

		for (BlockPos pos : BlockPos.betweenClosed(camera)) {
			BlockState state = level.getBlockState(pos);
			VoxelShape shape = state.getShape(level, pos).move(pos.getX(), pos.getY(), pos.getZ());

			if (!INVISIBLE.contains(state.getBlock()) && Shapes.joinIsNotEmpty(shape, cameraShape, BooleanOp.AND)) {
				return "touches " + name(state) + " at " + format(pos);
			}

			if (!state.getFluidState().isEmpty() && camera.minY < pos.getY() + state.getFluidState().getHeight(level, pos)) {
				return "is in " + name(state) + " at " + format(pos);
			}
		}

		return null;
	}

	static String name(BlockState state) {
		return state.getBlock().getName().getString().toLowerCase(Locale.ROOT);
	}

	static String format(BlockPos pos) {
		return pos.getX() + " " + pos.getY() + " " + pos.getZ();
	}

	private static void checkMotion(List<CameraPose> poses, int fps, List<String> problems) {
		double fastest = 0;
		double sharpest = 0;

		for (int i = 1; i < poses.size(); i++) {
			CameraPose previous = poses.get(i - 1);
			CameraPose current = poses.get(i);
			fastest = Math.max(fastest, previous.position().distanceTo(current.position()) * fps);
			sharpest = Math.max(sharpest, previous.degreesTo(current) * fps);
		}

		if (fastest > MAX_BLOCKS_PER_SECOND) {
			problems.add(String.format(Locale.ROOT,
					"The camera flies at up to %.0f blocks per second. Stay under %.0f: use more seconds or a shorter path.",
					fastest, MAX_BLOCKS_PER_SECOND));
		}

		if (sharpest > MAX_DEGREES_PER_SECOND) {
			problems.add(String.format(Locale.ROOT,
					"The camera turns by up to %.0f degrees per second. Stay under %.0f: move the targets closer together or use more seconds.",
					sharpest, MAX_DEGREES_PER_SECOND));
		}
	}
}
