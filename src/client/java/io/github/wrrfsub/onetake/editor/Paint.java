package io.github.wrrfsub.onetake.editor;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** Draws shapes and text. Text is placed by the middle of its line. */
final class Paint {
	static final int ICON = 16;
	private static final String ELLIPSIS = "...";

	private Paint() {
	}

	static void text(GuiGraphicsExtractor graphics, Type type, String text, int x, int middle, int color) {
		graphics.text(type.font(), text, x, middle + type.offset(), color, false);
	}

	static void text(GuiGraphicsExtractor graphics, Type type, FormattedCharSequence text, int x, int middle, int color) {
		graphics.text(type.font(), text, x, middle + type.offset(), color, false);
	}

	static void text(GuiGraphicsExtractor graphics, Type type, Component text, int x, int middle, int color) {
		text(graphics, type, text.getString(), x, middle, color);
	}

	static void centered(GuiGraphicsExtractor graphics, Type type, String text, int x, int middle, int color) {
		text(graphics, type, text, x - type.width(text) / 2, middle, color);
	}

	static void icon(GuiGraphicsExtractor graphics, Icon icon, int x, int middle, int color) {
		text(graphics, Type.ICON, icon.text(), x, middle, color);
	}

	static String shorten(Type type, String text, int width) {
		if (type.width(text) <= width) {
			return text;
		}

		return type.font().plainSubstrByWidth(text, Math.max(0, width - type.width(ELLIPSIS))) + ELLIPSIS;
	}

	/** A rectangle with round corners and smooth edges. */
	static void rounded(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int radius, int color) {
		int size = Math.min(radius, Math.min(width, height) / 2);

		if (width <= 0 || height <= 0) {
			return;
		}

		graphics.fill(x, y + size, x + width, y + height - size, color);

		for (int row = 0; row < size; row++) {
			double depth = size - row - 0.5;
			double inset = size - Math.sqrt(size * size - depth * depth);
			int whole = (int) Math.ceil(inset);
			int edge = faded(color, whole - inset);

			for (int line : new int[] {y + row, y + height - 1 - row}) {
				graphics.fill(x + whole, line, x + width - whole, line + 1, color);

				if (whole > 0) {
					graphics.fill(x + whole - 1, line, x + whole, line + 1, edge);
					graphics.fill(x + width - whole, line, x + width - whole + 1, line + 1, edge);
				}
			}
		}
	}

	static void framed(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int radius, int color, int border) {
		rounded(graphics, x, y, width, height, radius, border);
		rounded(graphics, x + 1, y + 1, width - 2, height - 2, radius - 1, color);
	}

	/** Makes the corners of something that is already drawn look round, by painting what is behind it over them. */
	static void cutCorners(GuiGraphicsExtractor graphics, Area area, int radius, int background) {
		int size = Math.min(radius, Math.min(area.width(), area.height()) / 2);

		for (int row = 0; row < size; row++) {
			double depth = size - row - 0.5;
			double inset = size - Math.sqrt(size * size - depth * depth);
			int whole = (int) inset;
			int edge = faded(background, inset - whole);

			for (int line : new int[] {area.y() + row, area.bottom() - 1 - row}) {
				graphics.fill(area.x(), line, area.x() + whole, line + 1, background);
				graphics.fill(area.x() + whole, line, area.x() + whole + 1, line + 1, edge);
				graphics.fill(area.right() - whole, line, area.right(), line + 1, background);
				graphics.fill(area.right() - whole - 1, line, area.right() - whole, line + 1, edge);
			}
		}
	}

	/** A frame that is two pixels wide. */
	static void outlined(GuiGraphicsExtractor graphics, Area area, int color) {
		graphics.fill(area.x() + 2, area.y() - 1, area.right() - 2, area.y() + 1, color);
		graphics.fill(area.x() + 2, area.bottom() - 1, area.right() - 2, area.bottom() + 1, color);
		graphics.fill(area.x() - 1, area.y() + 1, area.x() + 1, area.bottom() - 1, color);
		graphics.fill(area.right() - 1, area.y() + 1, area.right() + 1, area.bottom() - 1, color);
	}

	static void dot(GuiGraphicsExtractor graphics, int x, int middle, int size, int color) {
		rounded(graphics, x, middle - size / 2, size, size, size / 2, color);
	}

	static int faded(int color, double opacity) {
		int alpha = (int) Math.round((color >>> 24) * Math.clamp(opacity, 0, 1));
		return alpha << 24 | color & 0xFFFFFF;
	}

	/** @param amount 0 for the first colour, 1 for the second */
	static int mixed(int from, int to, double amount) {
		int result = 0;

		for (int shift = 0; shift < 32; shift += 8) {
			int start = from >>> shift & 0xFF;
			int end = to >>> shift & 0xFF;
			result |= (int) Math.round(start + (end - start) * amount) << shift;
		}

		return result;
	}
}
