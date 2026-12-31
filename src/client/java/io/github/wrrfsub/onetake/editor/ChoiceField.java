package io.github.wrrfsub.onetake.editor;

import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** A setting with a few values, which are shown in a menu. */
final class ChoiceField extends Field {
	private final Overlay overlay;
	private final Supplier<String> value;
	private final Consumer<Menu> fill;

	/** @param fill adds the values to the menu */
	ChoiceField(Overlay overlay, Component label, Supplier<String> value, Consumer<Menu> fill) {
		super(label);
		this.overlay = overlay;
		this.value = value;
		this.fill = fill;
	}

	@Override
	String value() {
		return value.get();
	}

	@Override
	void drawValue(GuiGraphicsExtractor graphics, Area box, int middle) {
		Paint.text(graphics, Type.TEXT, Paint.shorten(Type.TEXT, value(), box.width() - 32), box.x() + 9, middle, Theme.TEXT);
		Paint.icon(graphics, Icon.DOWN, box.right() - 21, middle, Theme.MUTED);
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		Menu menu = new Menu().at(box().x(), box().bottom() + 4);
		fill.accept(menu);
		overlay.open(menu);
	}
}
