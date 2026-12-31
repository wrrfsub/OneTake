package io.github.wrrfsub.onetake.editor;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;

/** One setting: its name on the left, and its value on the right. */
abstract class Field extends AbstractWidget {
	private static final double VALUE_SHARE = 0.54;
	private static final int PADDING = 9;

	final Smooth hover = new Smooth(0.12, 0);

	Field(Component label) {
		super(0, 0, 0, Theme.ROW, label);
	}

	abstract String value();

	/** The part that can be changed. */
	Area box() {
		int boxWidth = (int) (width * VALUE_SHARE);
		return new Area(getRight() - boxWidth, getY(), boxWidth, height);
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		Area box = box();
		int middle = getY() + height / 2;
		double amount = hover.follow(isHovered() ? 1 : 0);
		Paint.text(graphics, Type.TEXT, Paint.shorten(Type.TEXT, getMessage().getString(), box.x() - getX() - 4), getX(), middle, Theme.MUTED);
		Paint.rounded(graphics, box.x(), box.y(), box.width(), box.height(), Theme.RADIUS, Paint.mixed(Theme.RAISED, Theme.HOVERED, amount));
		drawValue(graphics, box, middle);
	}

	void drawValue(GuiGraphicsExtractor graphics, Area box, int middle) {
		Paint.text(graphics, Type.TEXT, Paint.shorten(Type.TEXT, value(), box.width() - 2 * PADDING), box.x() + PADDING, middle, Theme.TEXT);
	}

	@Override
	public void playDownSound(SoundManager sounds) {
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		output.add(NarratedElementType.TITLE, Component.empty().append(getMessage()).append(" " + value()));
	}
}
