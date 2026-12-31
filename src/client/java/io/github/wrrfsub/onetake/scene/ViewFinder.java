package io.github.wrrfsub.onetake.scene;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.DoubleStream;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import io.github.wrrfsub.onetake.camera.Keyframe;

/** Finds camera positions with a free view of a spot. */
public final class ViewFinder {
	private static final int DIRECTIONS = 16;
	private static final double[] ELEVATIONS = {8, 20, 35};
	private static final double MIN_DISTANCE = 14;
	private static final double MAX_DISTANCE = 110;
	private static final double SIZES_AWAY = 1.3;
	private static final double LOW_CAMERA_BONUS = 0.004;
	private static final double SEEN = 0.4;
	private static final float FOV = 60;

	private record Candidate(Keyframe view, double score) {
	}

	private final Level level;
	private final PathInspector inspector;

	public ViewFinder(Level level) {
		this.level = level;
		this.inspector = new PathInspector(level);
	}

	public Optional<Keyframe> find(Spot spot) {
		double distance = Math.clamp(spot.size() * SIZES_AWAY, MIN_DISTANCE, MAX_DISTANCE);
		Vec3 target = spot.box().getCenter();

		return DoubleStream.of(ELEVATIONS).boxed()
				.flatMap(elevation -> IntStream.range(0, DIRECTIONS).mapToObj(i -> {
					Vec3 offset = Vec3.directionFromRotation((float) -elevation, i * 360F / DIRECTIONS).scale(distance);
					Vec3 position = target.add(offset);
					double seen = inspector.obstacle(position) == null ? visiblePart(position, spot.box()) : 0;
					return new Candidate(new Keyframe(position, target, FOV), seen < SEEN ? 0 : seen - elevation * LOW_CAMERA_BONUS);
				}))
				.filter(candidate -> candidate.score() > 0)
				.max(Comparator.comparingDouble(Candidate::score))
				.map(Candidate::view);
	}

	private double visiblePart(Vec3 from, AABB box) {
		double middle = box.minY + box.getYsize() / 2;
		Vec3 center = box.getCenter();
		List<Vec3> points = Stream.of(
				center, center.with(Direction.Axis.Y, box.maxY),
				new Vec3(box.minX, middle, box.minZ), new Vec3(box.maxX, middle, box.minZ),
				new Vec3(box.minX, middle, box.maxZ), new Vec3(box.maxX, middle, box.maxZ)).toList();
		return (double) points.stream().filter(point -> sees(from, point, box)).count() / points.size();
	}

	private boolean sees(Vec3 from, Vec3 point, AABB box) {
		HitResult hit = level.clip(new ClipContext(from, point, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty()));
		return hit.getType() == HitResult.Type.MISS || box.inflate(1).contains(hit.getLocation());
	}
}
