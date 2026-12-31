package io.github.wrrfsub.onetake.editor;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.MultilineTextField;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;

/** Where the player writes to the AI. Grows with the text. */
final class TextBox extends AbstractWidget {
	private static final int SPACE = InputConstants.getKey("key.keyboard.space").getValue();
	private static final int LINE = 17;
	private static final int PADDING = 10;
	private static final int MAX_LINES = 7;
	private static final int MAX_LENGTH = 2000;
	private static final int BLINK_MILLIS = 530;

	/** @param end the first letter after the line */
	private record Line(int start, int end) {
	}

	private static final class Text extends MultilineTextField {
		private Text(int width) {
			super(Type.TEXT.font(), width);
		}

		private List<Line> lines() {
			List<Line> lines = new ArrayList<>();
			iterateLines().forEach(view -> lines.add(new Line(view.beginIndex(), view.endIndex())));
			return lines;
		}

		private Line selection() {
			return new Line(getSelected().beginIndex(), getSelected().endIndex());
		}
	}

	private final Component hint;
	private final Runnable send;
	private Text text;
	private int textWidth;
	private long lastInput;

	TextBox(Component label, Component hint, Runnable send) {
		super(0, 0, 0, 0, label);
		this.hint = hint;
		this.send = send;
		this.text = create("", 100);
	}

	private static Text create(String value, int width) {
		Text field = new Text(width);
		field.setCharacterLimit(MAX_LENGTH);
		field.setValue(value);
		return field;
	}

	/** @param right how much space is left for the button at the end */
	void fit(int x, int bottom, int width, int right) {
		if (textWidth != width - PADDING - right) {
			textWidth = width - PADDING - right;
			text = create(text.value(), textWidth);
		}

		int lines = Math.clamp(text.getLineCount(), 1, MAX_LINES);
		int height = lines * LINE + 2 * PADDING - 1;
		setRectangle(width, height, x, bottom - height);
	}

	/** Without this the game sends no letters, only keys. */
	@Override
	public void setFocused(boolean focused) {
		super.setFocused(focused);
		Minecraft.getInstance().onTextInputFocusChange(this, focused);
	}

	String value() {
		return text.value();
	}

	void clear() {
		text.setValue("");
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		Paint.framed(graphics, getX(), getY(), width, height, 9, Theme.RAISED, isFocused() ? 0xFF4A4A58 : Theme.HOVERED);
		int x = getX() + PADDING;

		if (text.value().isEmpty()) {
			Paint.text(graphics, Type.TEXT, hint, x, getY() + PADDING + LINE / 2, Theme.FAINT);
		}

		graphics.enableScissor(getX(), getY() + 4, getRight(), getBottom() - 4);
		List<Line> lines = text.lines();

		for (int i = 0; i < lines.size(); i++) {
			drawLine(graphics, lines.get(i), i == text.getLineAtCursor(), x, lineTop(i));
		}

		graphics.disableScissor();
	}

	private void drawLine(GuiGraphicsExtractor graphics, Line line, boolean hasCursor, int x, int top) {
		String value = text.value();
		int from = Math.max(line.start(), text.selection().start());
		int to = Math.min(line.end(), text.selection().end());

		if (text.hasSelection() && from < to) {
			int left = x + Type.TEXT.width(value.substring(line.start(), from));
			graphics.fill(left, top, left + Type.TEXT.width(value.substring(from, to)), top + LINE, 0xFF54546A);
		}

		Paint.text(graphics, Type.TEXT, value.substring(line.start(), line.end()).stripTrailing(), x, top + LINE / 2, Theme.TEXT);

		if (isFocused() && hasCursor && (System.currentTimeMillis() - lastInput) / BLINK_MILLIS % 2 == 0) {
			int cursor = x + Type.TEXT.width(value.substring(line.start(), Math.max(line.start(), text.cursor())));
			graphics.fill(cursor, top + 1, cursor + 1, top + LINE - 1, Theme.TEXT);
		}
	}

	private int lineTop(int line) {
		int hidden = Math.max(0, text.getLineAtCursor() - MAX_LINES + 1);
		return getY() + PADDING + (line - hidden) * LINE;
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		text.setSelecting(event.hasShiftDown());
		seek(event);

		if (doubleClick) {
			text.selectWordAtCursor();
		}
	}

	@Override
	protected void onDrag(MouseButtonEvent event, double deltaX, double deltaY) {
		text.setSelecting(true);
		seek(event);
		text.setSelecting(false);
	}

	/** The game thinks that every line is as high as in its own font. */
	private void seek(MouseButtonEvent event) {
		lastInput = System.currentTimeMillis();
		double line = (event.y() - lineTop(0)) / LINE;
		text.seekCursorToPoint(event.x() - getX() - PADDING, line * Type.TEXT.font().lineHeight);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (!isFocused() || !event.isAllowedChatCharacter()) {
			return false;
		}

		lastInput = System.currentTimeMillis();
		text.insertText(event.codepointAsString());
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		lastInput = System.currentTimeMillis();

		if (event.isConfirmation() && event.key() != SPACE && !event.hasShiftDown()) {
			send.run();
			return true;
		}

		return text.keyPressed(event);
	}

	@Override
	public void playDownSound(SoundManager sounds) {
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
