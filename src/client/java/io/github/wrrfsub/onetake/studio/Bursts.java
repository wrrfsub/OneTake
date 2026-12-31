package io.github.wrrfsub.onetake.studio;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.phys.Vec3;

import io.github.wrrfsub.onetake.project.Burst;

/** Lets fireworks, lightning and other things happen while a shot is shown. */
public final class Bursts implements AutoCloseable {
	/** Far away from the numbers of the cast, see {@link io.github.wrrfsub.onetake.acting.Cast}. */
	private static int nextId = -1_000_000_000;
	private static final double LONGEST_STEP = 0.5;
	private static final int[] FIREWORK_COLORS = {0xFFC83D, 0xFF5A4F, 0x5CC8FF, 0xB07CFF, 0x7CFF8A, 0xFFFFFF};
	private static final int WHITE = 0xFFFFFF;

	private final ClientLevel level;
	private final Random random = new Random(1);
	private final List<LightningBolt> bolts = new ArrayList<>();
	private List<Burst> current = List.of();
	private double last;

	public Bursts(ClientLevel level) {
		this.level = level;
	}

	/** Has to be called for each frame, with the time since the start of the shot in seconds. */
	public void show(List<Burst> bursts, double second) {
		boolean goesOn = current == bursts && second >= last && second - last < LONGEST_STEP;
		double from = goesOn ? last : second < LONGEST_STEP ? -1 : second;
		current = bursts;
		last = second;
		bursts.stream().filter(burst -> burst.at() > from && burst.at() <= second).forEach(this::start);
	}

	private void start(Burst burst) {
		Vec3 place = burst.position();
		int color = burst.color() == null ? FIREWORK_COLORS[random.nextInt(FIREWORK_COLORS.length)] : burst.color();

		switch (burst.kind()) {
			case FIREWORK -> startFirework(place, color);
			case LIGHTNING -> startLightning(place);
			case EXPLOSION -> {
				particle(ParticleTypes.EXPLOSION_EMITTER, place, Vec3.ZERO);
				spread(ParticleTypes.LARGE_SMOKE, place, 60, 0.35);
				spread(ParticleTypes.LAVA, place, 25, 0.4);
			}
			case MAGIC -> {
				spread(ParticleTypes.END_ROD, place, 70, 0.22);
				spread(new DustParticleOptions(color, 1.6F), place, 90, 0.9);
			}
			case HEARTS -> spread(ParticleTypes.HEART, place, 14, 0.9);
			case SMOKE -> {
				spread(ParticleTypes.POOF, place, 60, 0.14);
				spread(ParticleTypes.CAMPFIRE_COSY_SMOKE, place, 14, 0.03);
			}
		}
	}

	/** A rocket that explodes at once. It never gets into the world, so nobody sees it. */
	private void startFirework(Vec3 place, int color) {
		FireworkExplosion.Shape shape = random.nextInt(4) == 0 ? FireworkExplosion.Shape.BURST : FireworkExplosion.Shape.LARGE_BALL;
		ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
		rocket.set(DataComponents.FIREWORKS, new Fireworks(1, List.of(
				new FireworkExplosion(shape, IntList.of(color, color, WHITE), IntList.of(color), true, true))));
		new FireworkRocketEntity(level, place.x, place.y, place.z, rocket).handleEntityEvent(EntityEvent.FIREWORKS_EXPLODE);
	}

	private void startLightning(Vec3 place) {
		LightningBolt bolt = new LightningBolt(EntityTypes.LIGHTNING_BOLT, level);
		bolt.setId(nextId--);
		bolt.setPos(place);
		bolts.add(bolt);
		level.addEntity(bolt);
	}

	/** @param speed how fast the particles fly away, or how far they are away if they don't fly */
	private void spread(ParticleOptions particle, Vec3 place, int count, double speed) {
		for (int i = 0; i < count; i++) {
			Vec3 direction = new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalize().scale(speed * (0.4 + 0.6 * random.nextDouble()));
			particle(particle, place.add(direction), direction);
		}
	}

	private void particle(ParticleOptions particle, Vec3 place, Vec3 speed) {
		level.addParticle(particle, true, true, place.x, place.y, place.z, speed.x, speed.y, speed.z);
	}

	@Override
	public void close() {
		bolts.forEach(bolt -> level.removeEntity(bolt.getId(), Entity.RemovalReason.DISCARDED));
		bolts.clear();
	}
}
