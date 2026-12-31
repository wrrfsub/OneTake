package io.github.wrrfsub.onetake.mixin;

import java.util.List;

import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The packet can only be made from players on a server, and there is none. */
@Mixin(ClientboundPlayerInfoUpdatePacket.class)
public interface PlayerInfoUpdateAccessor {
	@Mutable
	@Accessor("entries")
	void onetake$setEntries(List<ClientboundPlayerInfoUpdatePacket.Entry> entries);
}
