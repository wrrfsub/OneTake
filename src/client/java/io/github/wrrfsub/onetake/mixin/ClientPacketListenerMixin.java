package io.github.wrrfsub.onetake.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import io.github.wrrfsub.onetake.replay.ReplayWorld;

/** Lets replays go to another dimension without closing the editor or stopping a take. */
@Mixin(ClientPacketListener.class)
abstract class ClientPacketListenerMixin {
	@WrapOperation(method = "startWaitingForNewLevel", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/Minecraft;setScreenAndShow(Lnet/minecraft/client/gui/screens/Screen;)V"))
	private void onetake$keepScreen(Minecraft minecraft, Screen screen, Operation<Void> original) {
		if (ReplayWorld.current().filter(ReplayWorld::isInWorld).isEmpty()) {
			original.call(minecraft, screen);
		}
	}
}
