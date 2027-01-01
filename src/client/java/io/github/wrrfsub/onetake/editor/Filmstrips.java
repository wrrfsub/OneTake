package io.github.wrrfsub.onetake.editor;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.stream.Collectors;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.github.wrrfsub.onetake.project.Look;
import io.github.wrrfsub.onetake.project.Project;
import io.github.wrrfsub.onetake.project.Shot;
import io.github.wrrfsub.onetake.replay.ReplayWorld;
import io.github.wrrfsub.onetake.studio.Studio;
import io.github.wrrfsub.onetake.video.ContactSheet;
import io.github.wrrfsub.onetake.video.Ffmpeg;
import io.github.wrrfsub.onetake.video.Library;

/**
 * Small pictures of the shots for the timeline. They come from the takes. For shots that aren't filmed yet, the camera
 * looks at them for a moment while the player does nothing.
 */
final class Filmstrips implements AutoCloseable {
	private static final Logger LOGGER = LoggerFactory.getLogger("onetake");
	private static final int HEIGHT = 96;
	private static final int FEWEST = 2;
	private static final int MOST = 8;
	private static final double CLOSE = 0.2;
	private static final long REST_MILLIS = 900;
	/** The game would have to load the world around the player again after a look at something farther away. */
	private static final double REACH = 64;
	private static final int FRAMES_TO_LOAD = 12;
	private static final int FRAMES_TO_CALM_DOWN = 6;

	private static final class Strip {
		private final Identifier id;
		private final Shot shot;
		private final BufferedImage raw;
		private final boolean[] filled;
		/** Also true for pictures from before the shot was changed, which are better than none. */
		private final boolean[] drawn;
		private final int width;
		private boolean fromTake;
		private boolean changed;
		private boolean registered;
		private Look look;

		private Strip(Identifier id, Shot shot, double aspect) {
			this.id = id;
			this.shot = shot;
			this.width = Math.max(1, (int) Math.round(HEIGHT * aspect));
			this.filled = new boolean[Math.clamp((int) Math.ceil(shot.seconds()), FEWEST, MOST)];
			this.drawn = new boolean[filled.length];
			this.raw = new BufferedImage(width * filled.length, HEIGHT, BufferedImage.TYPE_INT_RGB);
		}

		private double secondOf(int cell) {
			return shot.seconds() * (cell + 0.5) / filled.length;
		}

		/** @return the picture that is closest to a moment, or -1 if there is none yet */
		private int nearest(double second) {
			int nearest = -1;

			for (int i = 0; i < drawn.length; i++) {
				if (drawn[i] && (nearest < 0 || Math.abs(secondOf(i) - second) < Math.abs(secondOf(nearest) - second))) {
					nearest = i;
				}
			}

			return nearest;
		}

		private void fill(int cell, BufferedImage picture) {
			Graphics2D graphics = raw.createGraphics();
			graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			graphics.drawImage(picture, cell * width, 0, width, HEIGHT, null);
			graphics.dispose();
			filled[cell] = true;
			drawn[cell] = true;
			changed = true;
		}

		private void inherit(Strip old) {
			registered = old.registered;

			if (raw.getWidth() == old.raw.getWidth()) {
				raw.setData(old.raw.getData());
				System.arraycopy(old.drawn, 0, drawn, 0, drawn.length);
				look = old.look;
				changed = old.changed;
				return;
			}

			for (int i = 0; i < filled.length; i++) {
				int cell = old.nearest(old.shot.seconds() * (i + 0.5) / filled.length);

				if (cell >= 0) {
					fill(i, old.raw.getSubimage(cell * old.width, 0, old.width, HEIGHT));
					filled[i] = false;
				}
			}
		}
	}

	private record Peek(Strip strip, int index, int cell) {
	}

	private final Editor editor;
	private final Map<String, Strip> strips = new HashMap<>();
	private CompletableFuture<BufferedImage> reading;
	private Strip readingFor;
	private Peek peek;
	private int peekedFrames;
	private int calmFrames;
	private int names;
	private double aspect;
	private long lastInput = System.currentTimeMillis();

	Filmstrips(Editor editor) {
		this.editor = editor;
	}

	/** The player did something, so the camera must not look away now. */
	void wakeUp() {
		lastInput = System.currentTimeMillis();

		if (peek != null) {
			stopPeeking();
		}
	}

	/** Whether the live picture shows something else for a moment, so it has to stay as it was. */
	boolean isPeeking() {
		return peek != null || calmFrames > 0;
	}

	/** Has to be called before the screen is drawn, see {@link WorldPicture#prepare}. */
	void prepare(boolean canPeek) {
		Project project = editor.project();

		if (project.size().aspect() != aspect) {
			close();
			aspect = project.size().aspect();
		}

		Set<String> shown = project.shots().stream().map(Shot::name).collect(Collectors.toSet());
		strips.entrySet().removeIf(entry -> !shown.contains(entry.getKey()) && release(entry.getValue()));

		for (Shot shot : project.shots()) {
			update(shot);
		}

		readTakes();
		calmFrames = Math.max(0, calmFrames - 1);

		if (!canPeek || Studio.get().isFilming()) {
			if (peek != null) {
				stopPeeking();
			}
		} else if (peek != null) {
			keepPeeking();
		} else if (calmFrames == 0 && System.currentTimeMillis() - lastInput > REST_MILLIS && ReplayWorld.current().isEmpty()) {
			startPeeking();
		}
	}

	private void update(Shot shot) {
		Strip strip = strips.get(shot.name());

		if (strip == null || !strip.shot.looksLike(shot)) {
			Strip fresh = new Strip(strip != null ? strip.id : Identifier.fromNamespaceAndPath("onetake", "filmstrip_" + names++), shot, aspect);

			if (strip != null) {
				fresh.inherit(strip);
			}

			strips.put(shot.name(), fresh);
			strip = fresh;
		}

		Look look = shot.effects().look();

		if (strip.changed || look != strip.look && strip.registered) {
			strip.look = look;
			strip.changed = false;
			strip.registered = true;
			DynamicTexture texture = new DynamicTexture(() -> "OneTake filmstrip", CardPicture.convert(coloured(strip.raw, look)));
			WorldPicture.smoothen(texture);
			Minecraft.getInstance().getTextureManager().register(strip.id, texture);
		}
	}

	private static BufferedImage coloured(BufferedImage raw, Look look) {
		BufferedImage picture = new BufferedImage(raw.getWidth(), raw.getHeight(), BufferedImage.TYPE_INT_ARGB);

		for (int y = 0; y < raw.getHeight(); y++) {
			for (int x = 0; x < raw.getWidth(); x++) {
				int color = raw.getRGB(x, y);
				picture.setRGB(x, y, look == Look.NONE ? color : look.apply(color));
			}
		}

		return picture;
	}

	private void readTakes() {
		if (reading != null && reading.isDone()) {
			try {
				BufferedImage picture = reading.join();

				for (int i = 0; i < readingFor.filled.length; i++) {
					readingFor.fill(i, picture.getSubimage(i * readingFor.width, 0, readingFor.width, HEIGHT));
				}
			} catch (CompletionException e) {
				LOGGER.warn("OneTake can't read the pictures of {}", readingFor.shot.name(), e);
			}

			reading = null;
		}

		if (reading != null || Studio.get().isFilming()) {
			return;
		}

		for (Strip strip : strips.values()) {
			if (!strip.fromTake && editor.isFilmed(strip.shot)) {
				strip.fromTake = true;
				readingFor = strip;
				reading = CompletableFuture.supplyAsync(() -> read(strip));
				return;
			}
		}
	}

	private BufferedImage read(Strip strip) {
		Library library = editor.library();

		try {
			return Ffmpeg.find(library.programs()).strip(library.takeFile(strip.shot.name()), strip.shot.seconds(), strip.filled.length, strip.width, HEIGHT);
		} catch (IOException e) {
			throw new CompletionException(e);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new CompletionException(e);
		}
	}

	private void startPeeking() {
		for (int cell = 0; cell < MOST; cell++) {
			for (int i = 0; i < editor.project().shots().size(); i++) {
				Strip strip = strips.get(editor.project().shots().get(i).name());
				boolean near = strip.shot.keys().getFirst().view().position().distanceTo(editor.pose().position()) < REACH;

				if (near && !strip.fromTake && cell < strip.filled.length && !strip.filled[cell]) {
					peek = new Peek(strip, i, cell);
					peekedFrames = 0;
					keepPeeking();
					return;
				}
			}
		}
	}

	private void keepPeeking() {
		peekedFrames++;
		editor.peek(new Project.Moment(peek.index(), peek.strip().shot, peek.strip().secondOf(peek.cell())));
	}

	private void stopPeeking() {
		peek = null;
		calmFrames = FRAMES_TO_CALM_DOWN;
		editor.peek(null);
	}

	/** Called with every picture of the world, before it gets its colours. */
	void watch(RenderTarget picture) {
		if (peek != null) {
			if (peekedFrames >= FRAMES_TO_LOAD) {
				capture(picture, peek.strip(), peek.cell());
				stopPeeking();
			}

			return;
		}

		if (calmFrames > 0 || editor.isFlying()) {
			return;
		}

		editor.now().ifPresent(now -> {
			Strip strip = strips.get(now.shot().name());
			int cell = strip == null ? 0 : (int) Math.min(strip.filled.length - 1, now.second() / strip.shot.seconds() * strip.filled.length);

			if (strip != null && !strip.fromTake && !strip.filled[cell] && Math.abs(strip.secondOf(cell) - now.second()) < CLOSE) {
				capture(picture, strip, cell);
			}
		});
	}

	private static void capture(RenderTarget picture, Strip strip, int cell) {
		strip.filled[cell] = true;
		Screenshot.takeScreenshot(picture, image -> strip.fill(cell, shrink(image)));
	}

	private static BufferedImage shrink(NativeImage image) {
		try (image) {
			return ContactSheet.shrink(image.getPixelBytes(), image.getWidth(), image.getHeight());
		}
	}

	/** Fills an area with pictures of a shot, one next to the other. */
	void draw(GuiGraphicsExtractor graphics, Shot shot, Area area, int visibleLeft, int visibleRight) {
		Strip strip = strips.get(shot.name());

		if (strip == null || !strip.registered) {
			return;
		}

		Object pipeline = WorldPicture.pipeline("GUI_TEXTURED");
		int width = Math.max(1, strip.width * area.height() / HEIGHT);

		for (int x = area.x(); x < Math.min(area.right(), visibleRight); x += width) {
			int shown = Math.min(width, area.right() - x);

			if (x + shown < visibleLeft) {
				continue;
			}

			int cell = strip.nearest((x + shown / 2.0 - area.x()) / area.width() * shot.seconds());

			if (cell >= 0) {
				WorldPicture.blit(graphics, pipeline, strip.id, new Area(x, area.y(), shown, area.height()), cell * strip.width, 0,
						Math.max(1, strip.width * shown / width), HEIGHT, strip.raw.getWidth(), HEIGHT, 0xFFFFFFFF);
			}
		}
	}

	private static boolean release(Strip strip) {
		if (strip.registered) {
			Minecraft.getInstance().getTextureManager().release(strip.id);
		}

		return true;
	}

	@Override
	public void close() {
		strips.values().forEach(Filmstrips::release);
		strips.clear();
		reading = null;
		peek = null;
		editor.peek(null);
	}
}
