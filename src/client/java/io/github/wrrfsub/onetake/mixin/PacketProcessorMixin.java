package io.github.wrrfsub.onetake.mixin;

import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import io.github.wrrfsub.onetake.replay.ReplayRecorder;

@Mixin(targets = "net.minecraft.network.PacketProcessor$ListenerAndPacket")
abstract class PacketProcessorMixin {
	@Shadow
	@Final
	private PacketListener listener;

	@Shadow
	@Final
	private Packet<?> packet;

	@Inject(method = "handle", at = @At("HEAD"))
	private void onetake$record(CallbackInfo ci) {
		ReplayRecorder.get().notice(listener, packet);
	}
}
