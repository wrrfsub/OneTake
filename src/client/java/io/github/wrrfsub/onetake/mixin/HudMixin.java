package io.github.wrrfsub.onetake.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.gui.Hud;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import io.github.wrrfsub.onetake.studio.Studio;

@Mixin(Hud.class)
abstract class HudMixin {
	@ModifyExpressionValue(method = {"isHidden", "extractRenderState"},
			at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/Hud;isHidden:Z", opcode = Opcodes.GETFIELD))
	private boolean onetake$hideWithoutPlayerCamera(boolean original) {
		return original || Studio.get().hasCamera();
	}
}
