package io.github.wrrfsub.onetake.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LivingEntity.class)
public interface LivingEntityAccessor {
	@Accessor("swimAmount")
	void onetake$setSwimAmount(float amount);

	@Accessor("swimAmountO")
	void onetake$setSwimAmountO(float amount);
}
