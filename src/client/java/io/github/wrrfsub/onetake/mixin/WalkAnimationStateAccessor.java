package io.github.wrrfsub.onetake.mixin;

import net.minecraft.world.entity.WalkAnimationState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(WalkAnimationState.class)
public interface WalkAnimationStateAccessor {
	@Accessor("position")
	void onetake$setPosition(float position);

	@Accessor("speedOld")
	void onetake$setSpeedOld(float speed);
}
