package io.github.wrrfsub.onetake.replay;

import io.netty.channel.Channel;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;

/** A connection to nobody. The game needs one to be in a world. */
final class ReplayConnection extends Connection {
	ReplayConnection() {
		super(PacketFlow.CLIENTBOUND);
		new EmbeddedChannel(new ChannelInitializer<>() {
			@Override
			protected void initChannel(Channel channel) {
				configureInMemoryPipeline(channel.pipeline(), PacketFlow.CLIENTBOUND);
				configurePacketHandler(channel.pipeline());
			}
		});
	}

	@Override
	public void send(Packet<?> packet, ChannelFutureListener listener, boolean flush) {
	}
}
