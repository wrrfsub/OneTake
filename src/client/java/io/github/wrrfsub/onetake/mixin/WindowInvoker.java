package io.github.wrrfsub.onetake.mixin;

import com.mojang.blaze3d.platform.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Window.class)
public interface WindowInvoker {
	@Invoker("refreshFramebufferSize")
	void onetake$refreshFramebufferSize();
}
