package io.github.wrrfsub.onetake.editor;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.github.wrrfsub.onetake.project.Shot;
import io.github.wrrfsub.onetake.project.Text;
import io.github.wrrfsub.onetake.tool.Production;

/** The logo and the titles of a shot in the live picture, drawn by the same code as in the finished video. */
final class CardPicture implements AutoCloseable {
	private static final Logger LOGGER = LoggerFactory.getLogger("onetake");
	private static final Identifier ID = Identifier.fromNamespaceAndPath("onetake", "card_picture");

	/** What is drawn on a card. If this stays the same, so does the card. */
	private record Content(String picture, Text text, int width, int height) {
		private static final Content NOTHING = new Content(null, Text.NONE, 0, 0);

		private boolean isEmpty() {
			return picture == null && text.isEmpty();
		}
	}

	private final Production production;
	private Content wanted = Content.NOTHING;
	private Content shown = Content.NOTHING;
	private CompletableFuture<Optional<BufferedImage>> drawing;

	CardPicture(Production production) {
		this.production = production;
	}

	/** Has to be called before the screen is drawn, see {@link WorldPicture#prepare}. */
	void prepare(Shot shot, int width, int height) {
		Content content = shot == null ? Content.NOTHING
				: new Content(shot.picture(), shot.effects().text(), width, height);

		if (drawing != null && drawing.isDone()) {
			finish();
		}

		if (drawing == null && !content.equals(wanted)) {
			wanted = content;
			drawing = content.isEmpty() ? CompletableFuture.completedFuture(Optional.empty()) : CompletableFuture.supplyAsync(() -> {
				try {
					return production.card(shot, width, height);
				} catch (IOException | RuntimeException e) {
					LOGGER.warn("OneTake can't draw the titles of {}", shot.name(), e);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}

				return Optional.empty();
			});
		}
	}

	private void finish() {
		Optional<BufferedImage> card;

		try {
			card = drawing.join();
		} catch (CompletionException e) {
			LOGGER.warn("OneTake can't draw titles", e);
			card = Optional.empty();
		}

		drawing = null;
		release();

		if (card.isPresent()) {
			Minecraft.getInstance().getTextureManager().register(ID, new DynamicTexture(() -> "OneTake card", convert(card.get())));
			shown = wanted;
		}
	}

	private static NativeImage convert(BufferedImage card) {
		NativeImage image = new NativeImage(card.getWidth(), card.getHeight(), false);
		int[] row = new int[card.getWidth()];

		for (int y = 0; y < card.getHeight(); y++) {
			card.getRGB(0, y, row.length, 1, row, 0, row.length);

			for (int x = 0; x < row.length; x++) {
				image.setPixel(x, y, row[x]);
			}
		}

		return image;
	}

	/** @param scale how big it is, 1 is as big as the area */
	void draw(GuiGraphicsExtractor graphics, Area frame, double opacity, double scale) {
		if (!shown.isEmpty() && opacity > 0) {
			int width = (int) Math.round(frame.width() * scale);
			int height = (int) Math.round(frame.height() * scale);
			Area area = new Area(frame.x() + (frame.width() - width) / 2, frame.y() + (frame.height() - height) / 2, width, height);
			graphics.enableScissor(frame.x(), frame.y(), frame.right(), frame.bottom());
			WorldPicture.call(graphics, "blit", WorldPicture.pipeline("GUI_TEXTURED"), ID, area.x(), area.y(), 0F, 0F, area.width(), area.height(),
					shown.width(), shown.height(), shown.width(), shown.height(), Paint.faded(0xFFFFFFFF, opacity));
			graphics.disableScissor();
		}
	}

	private void release() {
		if (!shown.isEmpty()) {
			Minecraft.getInstance().getTextureManager().release(ID);
			shown = Content.NOTHING;
		}
	}

	@Override
	public void close() {
		release();
		wanted = Content.NOTHING;
	}
}
