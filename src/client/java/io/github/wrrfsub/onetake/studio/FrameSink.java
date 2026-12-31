package io.github.wrrfsub.onetake.studio;

import com.mojang.blaze3d.platform.NativeImage;

@FunctionalInterface
public interface FrameSink {
	/** Called on the render thread, in the order the frames were filmed. The sink has to close the image. */
	void accept(NativeImage image) throws Exception;
}
