package io.github.wrrfsub.onetake.acting;

import java.lang.reflect.Method;
import java.util.Arrays;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.SwingAnimation;

/** How somebody swings an arm. 26.2 keeps that in fields and 26.3 in an object, so it's read and written by reflection. */
final class Swing {
	private static final boolean HAS_FIELDS = Arrays.stream(LivingEntity.class.getFields()).anyMatch(field -> field.getName().equals("swingingArm"));

	private Swing() {
	}

	/** @return from 0 to 1 */
	static float progress(LivingEntity entity) {
		return (float) call(entity, HAS_FIELDS ? "getAttackAnim" : "getSwingAnimation", 1F);
	}

	/** @return the arm that moves, or null */
	static InteractionHand hand(LivingEntity entity) {
		if (HAS_FIELDS) {
			return (boolean) get(entity, "swinging") ? (InteractionHand) get(entity, "swingingArm") : null;
		}

		Object swing = call(entity, "getCurrentSwing");
		return swing == null ? null : (InteractionHand) call(swing, "hand");
	}

	/** Moves the arm, but not how far. That's up to the entity. */
	static void start(LivingEntity entity, InteractionHand hand) {
		if (HAS_FIELDS) {
			call(entity, "swing", hand, false);
		} else {
			call(entity, "swing", hand, SwingAnimation.DEFAULT, false);
		}
	}

	private static Object get(LivingEntity entity, String field) {
		try {
			return LivingEntity.class.getField(field).get(entity);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Can't read how somebody swings", e);
		}
	}

	private static Object call(Object target, String name, Object... arguments) {
		Class<?> type = target instanceof LivingEntity ? LivingEntity.class : target.getClass();
		Method method = Arrays.stream(type.getMethods())
				.filter(candidate -> candidate.getName().equals(name) && candidate.getParameterCount() == arguments.length)
				.findFirst().orElseThrow(() -> new IllegalStateException(type + " has no " + name));

		try {
			return method.invoke(target, arguments);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Can't use " + name, e);
		}
	}
}
