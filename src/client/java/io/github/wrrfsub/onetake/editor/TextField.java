package io.github.wrrfsub.onetake.editor;

import java.util.function.Consumer;
import java.util.function.Supplier;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** A setting that is a short text. */
final class TextField extends Field {
	private static final int BACKSPACE = InputConstants.getKey("key.keyboard.backspace").getValue();
	private static final int DELETE = InputConstants.getKey("key.keyboard.delete").getValue();
	private static final int HOME = InputConstants.getKey("key.keyboard.home").getValue();
	private static final int END = InputConstants.getKey("key.keyboard.end").getValue();
	private static final int PADDING = 9;
	private static final int BLINK_MILLIS = 530;

	private final Supplier<String> value;
	private final Consumer<String> change;
	private final Runnable finish;
	private final int maxLength;
	private String typed;
	private int cursor;
	private int hidden;
	private long lastInput;

	/** @param change called for every letter, {@code finish} when the text is done */
	TextField(Component label, Supplier<String> value, Consumer<String> change, Runnable finish, int maxLength) {
		super(label);
		this.value = value;
		this.change = change;
		this.finish = finish;
		this.maxLength = maxLength;
	}

	@Override
	String value() {
		return typed != null ? typed : value.get() == null ? "" : value.get();
	}

	@Override
	void drawValue(GuiGraphicsExtractor graphics, Area box, int middle) {
		String text = value();

		if (typed == null) {
			hidden = 0;
			Paint.text(graphics, Type.TEXT, text.isEmpty() ? "–" : Paint.shorten(Type.TEXT, text, box.width() - 2 * PADDING), box.x() + PADDING, middle,
					text.isEmpty() ? Theme.FAINT : Theme.TEXT);
			return;
		}

		int before = Type.TEXT.width(text.substring(0, cursor));
		int space = box.width() - 2 * PADDING;
		hidden = Math.clamp(hidden, Math.max(0, before - space), before);
		graphics.enableScissor(box.x() + PADDING - 1, box.y(), box.right() - PADDING + 2, box.bottom());
		Paint.text(graphics, Type.TEXT, text, box.x() + PADDING - hidden, middle, Theme.TEXT);

		if ((System.currentTimeMillis() - lastInput) / BLINK_MILLIS % 2 == 0) {
			int x = box.x() + PADDING + before - hidden;
			graphics.fill(x, middle - 7, x + 1, middle + 7, Theme.TEXT);
		}

		graphics.disableScissor();
		graphics.fill(box.x() + 2, box.bottom() - 2, box.right() - 2, box.bottom() - 1, Theme.ACCENT);
	}

	/** Starts to type at the end of the text. The field needs the focus for that. */
	void edit() {
		typed = value();
		cursor = typed.length();
		lastInput = System.currentTimeMillis();
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		if (typed == null) {
			typed = value();
		}

		double x = event.x() - box().x() - PADDING + hidden;
		cursor = 0;

		while (cursor < typed.length() && Type.TEXT.width(typed.substring(0, cursor + 1)) <= x + 3) {
			cursor++;
		}

		lastInput = System.currentTimeMillis();
	}

	@Override
	public void setFocused(boolean focused) {
		super.setFocused(focused);
		Minecraft.getInstance().onTextInputFocusChange(this, focused);

		if (!focused && typed != null) {
			typed = null;
			finish.run();
		}
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (typed == null || !event.isAllowedChatCharacter()) {
			return false;
		}

		insert(event.codepointAsString());
		return true;
	}

	/** @return false if the text is done */
	@Override
	public boolean keyPressed(KeyEvent event) {
		if (typed == null || event.isEscape() || event.key() != InputConstants.getKey("key.keyboard.space").getValue() && event.isConfirmation()) {
			return false;
		}

		lastInput = System.currentTimeMillis();

		if (event.isPaste()) {
			insert(Minecraft.getInstance().keyboardHandler.getClipboard().replaceAll("\\s+", " "));
		} else if (event.key() == BACKSPACE && cursor > 0) {
			remove(event.hasControlDownWithQuirk() ? 0 : cursor - 1, cursor);
		} else if (event.key() == DELETE && cursor < typed.length()) {
			remove(cursor, cursor + 1);
		} else if (event.isLeft()) {
			cursor = Math.max(0, cursor - 1);
		} else if (event.isRight()) {
			cursor = Math.min(typed.length(), cursor + 1);
		} else if (event.key() == HOME) {
			cursor = 0;
		} else if (event.key() == END) {
			cursor = typed.length();
		}

		return true;
	}

	private void insert(String text) {
		String fitting = text.substring(0, Math.min(text.length(), maxLength - typed.length()));
		typed = typed.substring(0, cursor) + fitting + typed.substring(cursor);
		cursor += fitting.length();
		lastInput = System.currentTimeMillis();
		change.accept(typed);
	}

	private void remove(int from, int to) {
		typed = typed.substring(0, from) + typed.substring(to);
		cursor = from;
		change.accept(typed);
	}
}
