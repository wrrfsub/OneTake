package io.github.wrrfsub.onetake.video;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.font.TextAttribute;
import java.awt.font.TextLayout;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.Optional;

/** What is shown over a shot: a logo, a title, or both. The editor and the finished video show the same picture. */
public final class Card {
	/** When the card starts to appear, and how long that takes, in seconds. */
	static final double DELAY = 0.4;
	static final double FADE = 0.5;

	private static final double LOGO_WIDTH = 0.42;
	private static final double LOGO_HEIGHT = 0.5;
	private static final double TEXT_WIDTH = 0.86;
	private static final double TITLE_SIZE = 0.13;
	private static final double SUBTITLE_SHARE = 0.36;
	private static final float SUBTITLE_SPACING = 0.12F;
	private static final int SHADOW_STEPS = 9;
	private static Font strong;
	private static Font medium;

	private Card() {
	}

	/** @return how visible the card is, from 0 to 1 */
	public static double opacityAt(double second, double shotSeconds) {
		return Math.clamp(Math.min((second - DELAY) / FADE, (shotSeconds - second) / FADE), 0, 1);
	}

	/** Text can be null. */
	public static BufferedImage draw(Optional<BufferedImage> logo, String title, String subtitle, int width, int height) throws IOException {
		BufferedImage card = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphics = card.createGraphics();
		graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		graphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);

		try {
			double size = Math.min(height * TITLE_SIZE, width * TITLE_SIZE * 0.8);
			double logoHeight = logo.map(picture -> drawLogo(graphics, picture, width, height, title != null || subtitle != null)).orElse(0.0);
			double top = logoHeight > 0 ? logoHeight + size * 0.5 : height / 2.0 - size * (title == null ? 0.2 : subtitle == null ? 0.5 : 0.8);

			if (title != null) {
				top += drawText(graphics, title, font(true, size), width, top) + size * 0.28;
			}

			if (subtitle != null) {
				drawText(graphics, subtitle, spaced(font(false, size * SUBTITLE_SHARE)), width, top);
			}
		} finally {
			graphics.dispose();
		}

		return card;
	}

	/** @return where the logo ends */
	private static double drawLogo(Graphics2D graphics, BufferedImage logo, int width, int height, boolean hasText) {
		double scale = Math.min(width * LOGO_WIDTH / logo.getWidth(), height * LOGO_HEIGHT / logo.getHeight());
		double logoHeight = logo.getHeight() * scale;
		double top = (height - logoHeight) / 2 - (hasText ? height * 0.1 : 0);
		BufferedImage picture = shrunk(logo, scale);
		double left = (width - logo.getWidth() * scale) / 2;
		graphics.drawImage(picture, (int) Math.round(left), (int) Math.round(top),
				(int) Math.round(logo.getWidth() * scale), (int) Math.round(logoHeight), null);
		return top + logoHeight;
	}

	/** Halves a big picture until it's almost small enough, because it gets rough edges if it shrinks in one step. */
	private static BufferedImage shrunk(BufferedImage picture, double scale) {
		BufferedImage current = picture;

		for (double left = scale; left < 0.5 && current.getWidth() > 1 && current.getHeight() > 1; left *= 2) {
			BufferedImage half = new BufferedImage(current.getWidth() / 2, current.getHeight() / 2, BufferedImage.TYPE_INT_ARGB);
			Graphics2D graphics = half.createGraphics();
			graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			graphics.drawImage(current, 0, 0, half.getWidth(), half.getHeight(), null);
			graphics.dispose();
			current = half;
		}

		return current;
	}

	/** @return the height of the letters */
	private static double drawText(Graphics2D graphics, String text, Font font, int width, double top) {
		FontRenderContext context = graphics.getFontRenderContext();
		TextLayout layout = new TextLayout(text, font, context);
		double shrink = Math.min(1, width * TEXT_WIDTH / layout.getBounds().getWidth());

		if (shrink < 1) {
			layout = new TextLayout(text, font.deriveFont((float) (font.getSize2D() * shrink)), context);
		}

		double size = font.getSize2D() * shrink;
		double letters = size * 0.73;
		double left = (width - layout.getBounds().getWidth()) / 2 - layout.getBounds().getX();
		Shape shape = layout.getOutline(AffineTransform.getTranslateInstance(left, top + letters));

		for (int i = SHADOW_STEPS; i > 0; i--) {
			graphics.setColor(new Color(0, 0, 0, 14));
			graphics.setStroke(new BasicStroke((float) (size * 0.035 * i), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			graphics.draw(shape);
		}

		graphics.setColor(Color.WHITE);
		graphics.fill(shape);
		return letters;
	}

	private static Font spaced(Font font) {
		return font.deriveFont(Map.of(TextAttribute.TRACKING, SUBTITLE_SPACING));
	}

	private static synchronized Font font(boolean isStrong, double size) throws IOException {
		if (strong == null) {
			strong = load("inter-semibold.ttf");
			medium = load("inter-medium.ttf");
		}

		return (isStrong ? strong : medium).deriveFont((float) size);
	}

	private static Font load(String file) throws IOException {
		try (InputStream input = Card.class.getResourceAsStream("/assets/onetake/font/" + file)) {
			return Font.createFont(Font.TRUETYPE_FONT, input);
		} catch (FontFormatException e) {
			throw new IOException("Can't read the font " + file, e);
		}
	}
}
