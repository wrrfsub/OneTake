package io.github.wrrfsub.onetake.editor;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** What is drawn over everything else: the open menu, or an explanation of what the mouse is on. */
final class Overlay {
	private static final long DELAY_MILLIS = 450;

	private Menu menu;
	private Object hovered;
	private Object explained;
	private long since;
	private String explanation = "";
	private String shortcut = "";
	private Area around;

	void open(Menu menu) {
		this.menu = menu;
	}

	void close() {
		menu = null;
	}

	Menu menu() {
		return menu;
	}

	/** Called every frame by the widget under the mouse. */
	void explain(Object widget, Area around, String explanation, String shortcut) {
		hovered = widget;
		this.around = around;
		this.explanation = explanation;
		this.shortcut = shortcut;
	}

	void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int width, int height) {
		if (hovered != explained) {
			explained = hovered;
			since = System.currentTimeMillis();
		}

		if (menu != null) {
			menu.draw(graphics, mouseX, mouseY, width, height);
		} else if (hovered != null && System.currentTimeMillis() - since > DELAY_MILLIS) {
			drawExplanation(graphics, width, height);
		}

		hovered = null;
	}

	private void drawExplanation(GuiGraphicsExtractor graphics, int width, int height) {
		int keyWidth = shortcut.isEmpty() ? 0 : Type.SMALL.width(shortcut) + 18;
		int boxWidth = Type.SMALL.width(explanation) + 18 + keyWidth;
		int x = Math.clamp(around.x() + around.width() / 2 - boxWidth / 2, Theme.GAP, Math.max(Theme.GAP, width - boxWidth - Theme.GAP));
		int y = around.bottom() + 6 + 24 > height ? around.y() - 30 : around.bottom() + 6;
		Paint.framed(graphics, x, y, boxWidth, 24, Theme.RADIUS, 0xFF26262E, 0xFF35353F);
		Paint.text(graphics, Type.SMALL, explanation, x + 9, y + 12, Theme.TEXT);

		if (keyWidth > 0) {
			Paint.rounded(graphics, x + boxWidth - keyWidth - 1, y + 4, keyWidth - 4, 16, 4, 0xFF3A3A45);
			Paint.text(graphics, Type.SMALL, shortcut, x + boxWidth - keyWidth + 6, y + 12, Theme.MUTED);
		}
	}
}
