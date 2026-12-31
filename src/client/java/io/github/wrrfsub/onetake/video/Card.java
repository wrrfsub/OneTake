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
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.github.wrrfsub.onetake.project.Text;

/** What is shown over a shot: a logo, a title, or both. The editor and the finished video show the same picture. */
public final class Card {
	private static final double LOGO_WIDTH = 0.42;
	private static final double LOGO_HEIGHT = 0.5;
	private static final double TEXT_WIDTH = 0.86;
	private static final double TITLE_SIZE = 0.13;
	private static final double SUBTITLE_SHARE = 0.36;
	private static final double PIXEL_SUBTITLE_SHARE = 0.55;
	private static final float SUBTITLE_SPACING = 0.12F;
	private static final double LETTER_HEIGHT = 0.73;
	private static final double LINE_HEIGHT = 1.05;
	private static final double PIXEL_GROWTH = 1.8;
	private static final double TOP = 0.2;
	private static final double MIDDLE = 0.5;
	private static final double BOTTOM = 0.72;
	private static final double SMALLEST = 0.7;
	private static final int MAX_LINES = 3;
	private static final int SHADOW_STEPS = 9;
	private static final Color OUTLINE = new Color(0x0B1024);
	private static final FontRenderContext CONTEXT = new FontRenderContext(null, true, true);
	private static Font strong;
	private static Font medium;

	private final Graphics2D graphics;
	private final Text text;
	private final Text.Style style;
	private final int width;
	private final int height;

	private Card(Graphics2D graphics, Text text, int width, int height) {
		this.graphics = graphics;
		this.text = text;
		this.style = text.style();
		this.width = width;
		this.height = height;
	}

	public static BufferedImage draw(Optional<BufferedImage> logo, Text text, int width, int height) throws IOException {
		BufferedImage card = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphics = card.createGraphics();
		graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		graphics.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);

		try {
			new Card(graphics, text, width, height).draw(logo);
		} finally {
			graphics.dispose();
		}

		return card;
	}

	private void draw(Optional<BufferedImage> logo) throws IOException {
		double size = Math.min(height * TITLE_SIZE, width * TITLE_SIZE * (style == Text.Style.CLEAN ? 0.8 : 1.1));
		double smallSize = size * (style == Text.Style.PIXEL ? PIXEL_SUBTITLE_SHARE : SUBTITLE_SHARE);
		double titleSize = style == Text.Style.PIXEL && logo.isEmpty() ? size * PIXEL_GROWTH : size;
		List<Shape> title = text.title() == null ? List.of() : write(text.title(), true, titleSize);
		List<Shape> subtitle = text.subtitle() == null ? List.of() : write(text.subtitle(), false, smallSize);
		double logoEnd = logo.map(picture -> drawLogo(graphics, picture, width, height, !text.isEmpty())).orElse(0.0);
		double gap = title.isEmpty() || subtitle.isEmpty() ? 0 : size * (style == Text.Style.PIXEL ? 0.45 : 0.3);
		double block = blockHeight(title) + gap + blockHeight(subtitle);
		double middle = height * place();
		double top = logoEnd > 0 ? logoEnd + size * 0.5 : middle - block / 2;
		Color color = text.color() == null ? Color.WHITE : new Color(text.color());
		top = paint(title, top, titleSize, subtitle.isEmpty() ? color : Color.WHITE);
		paint(subtitle, top + gap, smallSize, color);
	}

	private double place() {
		return switch (text.place()) {
			case AUTO -> style == Text.Style.CAPTION ? BOTTOM : MIDDLE;
			case TOP -> TOP;
			case MIDDLE -> MIDDLE;
			case BOTTOM -> BOTTOM;
		};
	}

	/** @return where the text ends */
	private double paint(List<Shape> lines, double top, double size, Color color) {
		double y = top;

		for (Shape line : lines) {
			Rectangle2D bounds = line.getBounds2D();
			Shape placed = AffineTransform.getTranslateInstance((width - bounds.getWidth()) / 2 - bounds.getX(), y).createTransformedShape(line);

			if (style == Text.Style.CLEAN) {
				paintShadow(placed, size);
			} else {
				paintOutline(placed, size);
			}

			graphics.setColor(color);
			graphics.fill(placed);
			y += lineHeight(line) * (line == lines.getLast() ? 1 : LINE_HEIGHT + 0.35);
		}

		return y;
	}

	private void paintShadow(Shape shape, double size) {
		graphics.setColor(new Color(0, 0, 0, 14));

		for (int i = SHADOW_STEPS; i > 0; i--) {
			graphics.setStroke(new BasicStroke((float) (size * 0.035 * i), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			graphics.draw(shape);
		}
	}

	private void paintOutline(Shape shape, double size) {
		graphics.setColor(OUTLINE);
		graphics.setStroke(new BasicStroke((float) (size * 0.2), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		graphics.draw(shape);
		Shape below = AffineTransform.getTranslateInstance(0, size * 0.07).createTransformedShape(shape);
		graphics.draw(below);
	}

	private static double lineHeight(Shape line) {
		return line.getBounds2D().getMaxY();
	}

	private static double blockHeight(List<Shape> lines) {
		return lines.stream().mapToDouble(line -> lineHeight(line) * (line == lines.getLast() ? 1 : LINE_HEIGHT + 0.35)).sum();
	}

	/** Uses more lines if the letters would get too small in one. All lines get letters of the same size. */
	private List<Shape> write(String words, boolean isTitle, double size) throws IOException {
		List<Shape> lines = List.of();
		double shrink = 0;

		for (int count = 1; count <= MAX_LINES && shrink < SMALLEST; count++) {
			List<Shape> attempt = new ArrayList<>();

			for (String line : split(words, count)) {
				attempt.add(shape(line, isTitle, size));
			}

			double widest = attempt.stream().mapToDouble(line -> line.getBounds2D().getWidth()).max().orElseThrow();
			double fits = Math.min(1, width * TEXT_WIDTH / widest);

			if (fits > shrink) {
				shrink = fits;
				lines = attempt;
			}
		}

		AffineTransform smaller = AffineTransform.getScaleInstance(shrink, shrink);
		return lines.stream().map(smaller::createTransformedShape).toList();
	}

	/** Splits words into lines that are about as long as each other. */
	private static List<String> split(String words, int count) {
		List<String> lines = new ArrayList<>();
		String rest = words;

		for (int left = count; left > 1 && rest.contains(" "); left--) {
			int goal = rest.length() / left;
			int before = rest.lastIndexOf(' ', goal);
			int after = rest.indexOf(' ', goal);
			int cut = before <= 0 || after > 0 && after - goal < goal - before ? after : before;
			lines.add(rest.substring(0, cut));
			rest = rest.substring(cut + 1);
		}

		lines.add(rest);
		return lines;
	}

	/** @return the letters, from 0 to the size of a capital letter */
	private Shape shape(String line, boolean isTitle, double size) throws IOException {
		double letters = size * LETTER_HEIGHT;

		if (style == Text.Style.PIXEL && PixelFont.canWrite(line)) {
			return PixelFont.write(line, letters / PixelFont.CAPITAL);
		}

		Font font = isTitle || style != Text.Style.CLEAN ? font(true, size) : spaced(font(false, size));
		return new TextLayout(line, font, CONTEXT).getOutline(AffineTransform.getTranslateInstance(0, letters));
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
