package io.github.wrrfsub.onetake.editor;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** A list of things to click on, for example what to do with a shot. */
final class Menu {
	private static final int HEIGHT = 28;
	private static final int HEADING = 24;
	private static final int DIVIDER = 9;
	private static final int PADDING = 5;
	private static final int MIN_WIDTH = 170;
	private static final int MAX_WIDTH = 340;

	private enum Kind {
		ACTION, HEADING, DIVIDER
	}

	/** @param action null if it can't be used right now */
	private record Item(Kind kind, Icon icon, String label, String detail, boolean chosen, Runnable action) {
		private int height() {
			return switch (kind) {
				case ACTION -> HEIGHT;
				case HEADING -> HEADING;
				case DIVIDER -> DIVIDER;
			};
		}
	}

	private final List<Item> items = new ArrayList<>();
	private final Smooth appearing = new Smooth(0.12, 0);
	private int x;
	private int y;
	private boolean above;
	private int scroll;
	private Area area = new Area(0, 0, 0, 0);

	/** @param y the top of the menu */
	Menu at(int x, int y) {
		this.x = x;
		this.y = y;
		return this;
	}

	/** @param y the bottom of the menu */
	Menu above(int x, int y) {
		above = true;
		return at(x, y);
	}

	Menu heading(Component label) {
		items.add(new Item(Kind.HEADING, null, label.getString(), "", false, null));
		return this;
	}

	Menu divider() {
		items.add(new Item(Kind.DIVIDER, null, "", "", false, null));
		return this;
	}

	Menu action(Icon icon, Component label, String detail, Runnable action) {
		items.add(new Item(Kind.ACTION, icon, label.getString(), detail, false, action));
		return this;
	}

	Menu choice(Component label, String detail, boolean chosen, Runnable action) {
		items.add(new Item(Kind.ACTION, null, label.getString(), detail, chosen, action));
		return this;
	}

	void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int screenWidth, int screenHeight) {
		int width = MIN_WIDTH;
		int content = 2 * PADDING;

		for (Item item : items) {
			int detail = item.detail().isEmpty() ? 0 : Type.SMALL.width(item.detail()) + 20;
			width = Math.max(width, Type.TEXT.width(item.label()) + detail + 48);
			content += item.height();
		}

		width = Math.min(MAX_WIDTH, width);
		int height = Math.min(content, screenHeight - 2 * Theme.GAP);
		int left = Math.clamp(x, Theme.GAP, Math.max(Theme.GAP, screenWidth - width - Theme.GAP));
		int top = Math.clamp(above ? y - height : y, Theme.GAP, Math.max(Theme.GAP, screenHeight - height - Theme.GAP));
		area = new Area(left, top, width, height);
		scroll = Math.clamp(scroll, 0, content - height);
		double opacity = appearing.follow(1);

		for (int i = 3; i > 0; i--) {
			Paint.rounded(graphics, left - i, top - i + 2, width + 2 * i, height + 2 * i, Theme.RADIUS + 2 + i, Paint.faded(0x30000000, opacity));
		}

		Paint.framed(graphics, left, top, width, height, Theme.RADIUS + 2, Paint.faded(Theme.PANEL, opacity), Paint.faded(Theme.HOVERED, opacity));
		graphics.enableScissor(left, top + 1, left + width, top + height - 1);
		int itemY = top + PADDING - scroll;

		for (Item item : items) {
			drawItem(graphics, item, itemY, area.contains(mouseX, mouseY) && mouseY >= itemY && mouseY < itemY + item.height(), opacity);
			itemY += item.height();
		}

		graphics.disableScissor();
	}

	private void drawItem(GuiGraphicsExtractor graphics, Item item, int top, boolean hovered, double opacity) {
		int left = area.x() + PADDING;
		int middle = top + item.height() / 2;

		if (item.kind() == Kind.DIVIDER) {
			graphics.fill(left + 4, middle, area.right() - PADDING - 4, middle + 1, Paint.faded(Theme.LINE, opacity));
			return;
		}

		if (item.kind() == Kind.HEADING) {
			Paint.text(graphics, Type.SMALL, Paint.shorten(Type.SMALL, item.label(), area.width() - 24), left + 8, middle, Paint.faded(Theme.FAINT, opacity));
			return;
		}

		if (hovered && item.action() != null) {
			Paint.rounded(graphics, left, top, area.width() - 2 * PADDING, item.height(), Theme.RADIUS - 1, Paint.faded(Theme.HOVERED, opacity));
		}

		int color = Paint.faded(item.action() == null ? Theme.FAINT : Theme.TEXT, opacity);
		Icon icon = item.chosen() ? Icon.CHECK : item.icon();

		if (icon != null) {
			Paint.icon(graphics, icon, left + 7, middle, item.chosen() ? Paint.faded(Theme.ACCENT, opacity) : color);
		}

		int detail = item.detail().isEmpty() ? 0 : Type.SMALL.width(item.detail()) + 12;
		Paint.text(graphics, Type.TEXT, Paint.shorten(Type.TEXT, item.label(), area.width() - 48 - detail), left + 30, middle, color);
		Paint.text(graphics, Type.SMALL, item.detail(), area.right() - PADDING - detail + 4, middle, Paint.faded(Theme.MUTED, opacity));
	}

	boolean contains(double mouseX, double mouseY) {
		return area.contains(mouseX, mouseY);
	}

	/** @return whether something was chosen, so that the menu can close */
	boolean click(double mouseY) {
		int top = area.y() + PADDING - scroll;

		for (Item item : items) {
			if (mouseY >= top && mouseY < top + item.height()) {
				if (item.action() != null) {
					item.action().run();
				}

				return item.action() != null;
			}

			top += item.height();
		}

		return false;
	}

	void scroll(double steps) {
		scroll -= (int) Math.round(steps * HEIGHT);
	}
}
