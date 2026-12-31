package io.github.wrrfsub.onetake.editor;

import java.util.function.BooleanSupplier;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;

/** A button with an icon, a label or both. Without a label, the label explains it when the mouse is on it. */
final class Button extends AbstractWidget {
	private static final int PADDING = 10;

	private final Overlay overlay;
	private final Runnable action;
	private final Smooth hover = new Smooth(0.12, 0);
	private Icon icon;
	private boolean labelled;
	private boolean accented;
	private boolean filled;
	private boolean opens;
	private String shortcut = "";
	private Component explanation = Component.empty();
	private BooleanSupplier lit = () -> false;

	Button(Overlay overlay, Icon icon, Component label, Runnable action) {
		super(0, 0, Theme.ROW, Theme.ROW, label);
		this.overlay = overlay;
		this.icon = icon;
		this.action = action;
		this.explanation = label;
	}

	Button labelled() {
		labelled = true;
		filled = true;
		resize();
		return this;
	}

	/** For the one thing that matters most. */
	Button accented() {
		accented = true;
		return this;
	}

	Button filled() {
		filled = true;
		return this;
	}

	/** Shows an arrow, because it opens a menu. */
	Button opening() {
		opens = true;
		resize();
		return this;
	}

	Button explained(Component explanation, String shortcut) {
		this.explanation = explanation;
		this.shortcut = shortcut;
		return this;
	}

	Button lit(BooleanSupplier lit) {
		this.lit = lit;
		return this;
	}

	void show(Icon icon, Component label) {
		if (this.icon != icon || !getMessage().equals(label)) {
			this.icon = icon;
			setMessage(label);
			resize();
		}
	}

	private void resize() {
		int text = labelled ? Type.TEXT.width(getMessage().getString()) + PADDING : 0;
		int picture = icon == null ? PADDING : Paint.ICON + (Theme.ROW - Paint.ICON) / 2 + (labelled ? 6 : 6);
		setWidth(picture + text + (opens ? 16 : 0));
	}

	Area area() {
		return new Area(getX(), getY(), width, height);
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		double amount = hover.follow(active && isHovered() ? 1 : 0);
		int base = accented ? Theme.ACCENT : filled ? Theme.RAISED : Paint.faded(Theme.HOVERED, 0);
		int back = Paint.mixed(base, accented ? Theme.ACCENT_HOVERED : Theme.HOVERED, amount);
		boolean on = lit.getAsBoolean();
		Paint.rounded(graphics, getX(), getY(), width, height, Theme.RADIUS, active || !accented ? back : Theme.RAISED);
		int color = !active ? Theme.FAINT : on ? Theme.ACCENT : accented || filled ? Theme.TEXT : Paint.mixed(Theme.MUTED, Theme.TEXT, amount);
		int middle = getY() + height / 2;
		int x = getX() + (icon == null ? PADDING : (Theme.ROW - Paint.ICON) / 2);

		if (icon != null) {
			Paint.icon(graphics, icon, x, middle, color);
			x += Paint.ICON + 6;
		}

		if (labelled) {
			Paint.text(graphics, Type.TEXT, getMessage(), x, middle, color);
		}

		if (opens) {
			Paint.icon(graphics, Icon.DOWN, getRight() - 20, middle, active ? Theme.MUTED : Theme.FAINT);
		}

		if (isHovered() && !explanation.getString().isEmpty()) {
			overlay.explain(this, area(), explanation.getString(), shortcut);
		}
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		action.run();
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (active && visible && event.isSelection()) {
			action.run();
			return true;
		}

		return false;
	}

	@Override
	public void playDownSound(SoundManager sounds) {
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
