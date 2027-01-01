package io.github.wrrfsub.onetake.editor;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Set;

import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.resource.CrossFrameResourcePool;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import io.github.wrrfsub.onetake.project.Look;

/**
 * A copy of what the camera sees, to draw it smaller on a screen. The classes for textures have other names in 26.2
 * than in 26.3, so the copy is made by reflection.
 */
final class WorldPicture implements AutoCloseable {
	private static final Identifier FIRST = Identifier.fromNamespaceAndPath("onetake", "world_picture");
	private static final Identifier SECOND = Identifier.fromNamespaceAndPath("onetake", "world_picture_2");
	private static final Method BLIT = find(GuiGraphicsExtractor.class, "blit", 13);

	private final CrossFrameResourcePool buffers = new CrossFrameResourcePool(3);
	private int width;
	private int height;
	private Identifier shown = FIRST;
	private Identifier before = SECOND;
	private int keptFor = -1;

	/** Has to be called before the screen is drawn, because the game doesn't expect textures to change after that. */
	void prepare(int newWidth, int newHeight) {
		if (newWidth == width && newHeight == height) {
			return;
		}

		width = newWidth;
		height = newHeight;
		keptFor = -1;
		register(FIRST);
		register(SECOND);
	}

	private void register(Identifier id) {
		DynamicTexture texture = new DynamicTexture("OneTake picture", width, height, false);
		smoothen(texture);
		Minecraft.getInstance().getTextureManager().register(id, texture);
	}

	void copy(RenderTarget source) {
		if (source.width != width || source.height != height) {
			return;
		}

		Object texture = call(Minecraft.getInstance().getTextureManager().getTexture(shown), "getTexture");
		Object encoder = call(call(RenderSystem.class, "getDevice"), "createCommandEncoder");
		call(encoder, "copyTextureToTexture", call(source, "getColorTexture"), texture, 0, 0, 0, 0, 0, width, height);
	}

	/** Remembers the picture, because a shot can start with the last one of the shot before. The next copy goes to another texture. */
	void keepFor(int shot) {
		Identifier last = shown;
		shown = before;
		before = last;
		keptFor = shot;
	}

	void forget() {
		keptFor = -1;
	}

	/** Changes the colours of what the camera sees. */
	void tint(RenderTarget target, Look look) {
		if (look == Look.NONE) {
			return;
		}

		PostChain chain = Minecraft.getInstance().getShaderManager()
				.getPostChain(Identifier.fromNamespaceAndPath("onetake", look.id()), Set.of(PostChain.MAIN_TARGET_ID));

		if (chain != null) {
			FrameGraphBuilder frame = new FrameGraphBuilder();
			chain.addToFrame(frame, target.width, target.height, PostChain.TargetBundle.of(PostChain.MAIN_TARGET_ID, frame.importExternal("main", target)));
			frame.execute(buffers);
			buffers.endFrame();
		}
	}

	/** Pictures look better without hard pixels if they are drawn in another size. */
	static void smoothen(AbstractTexture texture) {
		Object samplers = call(RenderSystem.class, "getSamplerCache");
		Method method = find(samplers.getClass(), "getClampToEdge", 1);
		Object linear = Arrays.stream(method.getParameterTypes()[0].getEnumConstants())
				.filter(constant -> constant.toString().equals("LINEAR")).findFirst().orElseThrow();

		try {
			Field sampler = AbstractTexture.class.getDeclaredField("sampler");
			sampler.setAccessible(true);
			sampler.set(texture, method.invoke(samplers, linear));
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Can't draw the picture of the world smoothly", e);
		}
	}

	double aspect() {
		return height == 0 ? 0 : (double) width / height;
	}

	/**
	 * Draws the middle of the picture so that it fills the rectangle without being stretched.
	 *
	 * @param zoom how much bigger it is, 1 is its real size
	 */
	void draw(GuiGraphicsExtractor graphics, Area area, double zoom) {
		if (width != 0) {
			graphics.fill(area.x(), area.y(), area.right(), area.bottom(), 0xFF000000);
			draw(graphics, shown, area, zoom, 0xFFFFFFFF);
		}
	}

	/** Draws the picture that was kept over the one of now. */
	void drawBefore(GuiGraphicsExtractor graphics, Area area, int shot, double opacity) {
		if (width != 0 && opacity > 0 && shot == keptFor) {
			draw(graphics, before, area, 1, (int) Math.round(opacity * 255) * 0x01010101);
		}
	}

	private void draw(GuiGraphicsExtractor graphics, Identifier id, Area area, double zoom, int color) {
		double wanted = (double) area.width() / area.height();
		int usedWidth = (int) Math.round(width * Math.min(1, wanted / aspect()) / zoom);
		int usedHeight = (int) Math.round(height * Math.min(1, aspect() / wanted) / zoom);
		blit(graphics, solid(), id, area, (width - usedWidth) / 2F, (height + usedHeight) / 2F, usedWidth, -usedHeight, width, height, color);
	}

	/** Draws a part of a texture. */
	static void blit(GuiGraphicsExtractor graphics, Object pipeline, Identifier id, Area area, float left, float top, int partWidth, int partHeight,
			int width, int height, int color) {
		try {
			BLIT.invoke(graphics, pipeline, id, area.x(), area.y(), left, top, area.width(), area.height(), partWidth, partHeight, width, height, color);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Can't draw a picture", e);
		}
	}

	/** Drawn like this on black, parts of the world that are a bit transparent keep their colour. */
	private static Object solid() {
		return pipeline("GUI_TEXTURED_PREMULTIPLIED_ALPHA");
	}

	static Object pipeline(String name) {
		try {
			return RenderPipelines.class.getField(name).get(null);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Can't draw the picture of the world", e);
		}
	}

	@Override
	public void close() {
		buffers.clear();

		if (width != 0) {
			Minecraft.getInstance().getTextureManager().release(FIRST);
			Minecraft.getInstance().getTextureManager().release(SECOND);
			width = 0;
			height = 0;
		}
	}

	static Object call(Object target, String name, Object... arguments) {
		boolean isStatic = target instanceof Class<?>;
		Class<?> type = isStatic ? (Class<?>) target : target.getClass();
		Method method = find(type, name, arguments.length);

		try {
			return method.invoke(isStatic ? null : target, arguments);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Can't copy the picture of the world", e);
		}
	}

	private static Method find(Class<?> type, String name, int parameters) {
		return Arrays.stream(type.getMethods())
				.filter(candidate -> candidate.getName().equals(name) && candidate.getParameterCount() == parameters)
				.findFirst()
				.orElseThrow(() -> new IllegalStateException(type + " has no " + name));
	}
}
