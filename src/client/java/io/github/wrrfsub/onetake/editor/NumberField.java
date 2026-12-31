package io.github.wrrfsub.onetake.editor;

import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import com.mojang.blaze3d.platform.InputConstants;

/** A number that is changed by dragging or scrolling, or typed in after a double click. */
final class NumberField extends Field {
	private static final int BACKSPACE = InputConstants.getKey("key.keyboard.backspace").getValue();
	private static final int MAX_LENGTH = 8;

	private final DoubleSupplier value;
	private final DoubleConsumer change;
	private final Runnable finish;
	private final DoubleFunction<String> format;
	private final double step;
	private double lowest;
	private double highest;
	private double dragged;
	private String typed;

	/**
	 * @param change called while the number changes
	 * @param finish called when the change is done
	 * @param step how much one pixel, scroll step or key press changes
	 */
	NumberField(Component label, DoubleSupplier value, DoubleConsumer change, Runnable finish, double step, DoubleFunction<String> format) {
		super(label);
		this.value = value;
		this.change = change;
		this.finish = finish;
		this.step = step;
		this.format = format;
	}

	/** Shows where the number is between two others. */
	NumberField between(double lowest, double highest) {
		this.lowest = lowest;
		this.highest = highest;
		return this;
	}

	@Override
	String value() {
		return typed != null ? typed : format.apply(value.getAsDouble());
	}

	@Override
	void drawValue(GuiGraphicsExtractor graphics, Area box, int middle) {
		if (highest > lowest && typed == null) {
			double share = Math.clamp((value.getAsDouble() - lowest) / (highest - lowest), 0, 1);
			graphics.enableScissor(box.x(), box.y(), box.x() + (int) Math.round(box.width() * share), box.bottom());
			Paint.rounded(graphics, box.x(), box.y(), box.width(), box.height(), Theme.RADIUS, 0xFF3A3A48);
			graphics.disableScissor();
		}

		super.drawValue(graphics, box, middle);

		if (typed != null) {
			graphics.fill(box.x(), box.bottom() - 2, box.right(), box.bottom(), Theme.ACCENT);
			int cursor = box.x() + 10 + Type.TEXT.width(typed);
			graphics.fill(cursor, middle - 7, cursor + 1, middle + 7, Theme.TEXT);
		}
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		dragged = value.getAsDouble();
		typed = doubleClick ? "" : null;
	}

	@Override
	protected void onDrag(MouseButtonEvent event, double deltaX, double deltaY) {
		if (!visible) {
			return;
		}

		typed = null;
		dragged += deltaX * step;
		change.accept(Math.round(dragged / step) * step);
	}

	@Override
	public void onRelease(MouseButtonEvent event) {
		finish.run();
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		return nudge(Math.signum(scrollY));
	}

	@Override
	public void setFocused(boolean focused) {
		super.setFocused(focused);
		Minecraft.getInstance().onTextInputFocusChange(this, focused);

		if (!focused) {
			typed = null;
		}
	}

	boolean isTyping() {
		return typed != null;
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (typed == null || typed.length() >= MAX_LENGTH || !"-0123456789.,".contains(event.codepointAsString())) {
			return false;
		}

		typed += event.codepointAsString().replace(',', '.');
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (typed == null) {
			return event.isLeft() ? nudge(-1) : event.isRight() && nudge(1);
		}

		if (event.key() == BACKSPACE) {
			typed = typed.isEmpty() ? "" : typed.substring(0, typed.length() - 1);
		} else if (event.isEscape()) {
			typed = null;
		} else if (event.isConfirmation()) {
			accept();
		}

		return true;
	}

	private void accept() {
		try {
			change.accept(Double.parseDouble(typed));
			finish.run();
		} catch (NumberFormatException e) {
			// Nothing that makes sense was typed, so the number stays as it is.
		}

		typed = null;
	}

	private boolean nudge(double steps) {
		if (!visible) {
			return false;
		}

		change.accept(value.getAsDouble() + steps * step);
		finish.run();
		return true;
	}
}
