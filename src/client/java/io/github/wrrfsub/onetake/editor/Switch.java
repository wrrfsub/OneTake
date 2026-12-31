package io.github.wrrfsub.onetake.editor;

import java.util.function.BooleanSupplier;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** A setting that is on or off. */
final class Switch extends Field {
	private static final int WIDTH = 34;
	private static final int HEIGHT = 18;

	private final BooleanSupplier value;
	private final Runnable toggle;
	private final Smooth position = new Smooth(0.15, 0);

	Switch(Component label, BooleanSupplier value, Runnable toggle) {
		super(label);
		this.value = value;
		this.toggle = toggle;
	}

	@Override
	String value() {
		return value.getAsBoolean() ? "on" : "off";
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		int middle = getY() + height / 2;
		double on = position.follow(value.getAsBoolean() ? 1 : 0);
		double amount = hover.follow(isHovered() ? 1 : 0);
		int off = Paint.mixed(Theme.HOVERED, 0xFF3A3A45, amount);
		int left = getRight() - WIDTH;
		Paint.text(graphics, Type.TEXT, getMessage(), getX(), middle, Theme.MUTED);
		Paint.rounded(graphics, left, middle - HEIGHT / 2, WIDTH, HEIGHT, HEIGHT / 2, Paint.mixed(off, Theme.ACCENT, on));
		Paint.dot(graphics, left + 3 + (int) Math.round(on * (WIDTH - HEIGHT)), middle, HEIGHT - 6, Theme.TEXT);
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		toggle.run();
	}
}
