package io.github.wrrfsub.onetake.editor;

import java.util.List;
import java.util.Locale;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;

import io.github.wrrfsub.onetake.acting.Performance;
import io.github.wrrfsub.onetake.project.Shot;
import io.github.wrrfsub.onetake.replay.ReplayEvent;
import io.github.wrrfsub.onetake.replay.ReplayInfo;
import io.github.wrrfsub.onetake.replay.ReplayWorld;

/** The whole replay, with everything that happened in it and the parts that are used by shots. */
final class ReplayBar extends AbstractWidget {
	static final int HEIGHT = 46;
	private static final int MARGIN = 16;
	private static final int LABEL = 98;
	private static final int REACH = 4;

	private final Editor editor;
	private final Overlay overlay;

	ReplayBar(Editor editor, Overlay overlay) {
		super(0, 0, 0, 0, Component.translatable("onetake.editor.replay_bar"));
		this.editor = editor;
		this.overlay = overlay;
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		ReplayWorld replay = ReplayWorld.current().orElse(null);

		if (replay == null) {
			return;
		}

		ReplayInfo info = replay.info();
		int middle = getY() + HEIGHT / 2;
		int top = getY() + 8;
		int bottom = getBottom() - 4;
		graphics.fill(getX(), getY(), getRight(), getBottom(), Theme.BACKGROUND);
		Paint.icon(graphics, Icon.HISTORY, getX() + MARGIN, middle, editor.isBrowsing() ? Theme.ACCENT : Theme.MUTED);
		Paint.text(graphics, Type.SMALL, time(replay.second()) + " / " + time(info.seconds()), getX() + MARGIN + 24, middle, Theme.TEXT);
		Paint.rounded(graphics, left(), top, right() - left(), bottom - top, Theme.RADIUS, Theme.PANEL);

		List<Shot> shots = editor.project().shots();

		for (int i = 0; i < shots.size(); i++) {
			Shot shot = shots.get(i);

			if (shot.effects().moment() != null) {
				int start = x(shot.effects().moment(), info);
				int end = Math.max(start + 3, x(shot.effects().moment() + shot.effects().pace().worldSecond(shot.seconds(), shot.seconds()), info));
				Paint.rounded(graphics, start, bottom - 9, Math.min(end, right()) - start, 7, 3, i == editor.selectedShot() ? Theme.MUTED : Theme.SHOT_SELECTED);
			}
		}

		ReplayEvent pointed = null;

		for (ReplayEvent event : info.events()) {
			int x = x(second(event), info);
			graphics.fill(x, top + 4, x + (event.type() == ReplayEvent.Type.MARK ? 2 : 1), top + 4 + height(event), color(event));

			if (isHovered() && Math.abs(mouseX - x) <= REACH && (pointed == null || height(event) > height(pointed))) {
				pointed = event;
			}
		}

		int head = x(replay.second(), info);
		graphics.fill(head, top - 3, head + 2, bottom + 2, editor.isBrowsing() ? Theme.ACCENT : Theme.TEXT);

		if (pointed != null) {
			int x = x(second(pointed), info);
			overlay.explain(pointed, new Area(x, getY(), 1, HEIGHT), Paint.shorten(Type.SMALL, pointed.text(), 320), time(second(pointed)));
		}
	}

	private static int height(ReplayEvent event) {
		return switch (event.type()) {
			case MARK -> 20;
			case DEATH, EXPLOSION, WORLD, APPEARS -> 14;
			case HIT -> 10;
			case CHAT -> 6;
			case BLOCKS -> 4;
		};
	}

	private static int color(ReplayEvent event) {
		return switch (event.type()) {
			case MARK -> Theme.ACCENT;
			case DEATH, EXPLOSION -> Theme.BUSY;
			case HIT -> 0xFFFF8A5B;
			case WORLD, APPEARS -> Theme.GOOD;
			case CHAT, BLOCKS -> Theme.FAINT;
		};
	}

	private static double second(ReplayEvent event) {
		return (double) event.tick() / Performance.TICKS_PER_SECOND;
	}

	private static String time(double seconds) {
		return String.format(Locale.ROOT, "%d:%04.1f", (int) seconds / 60, seconds % 60);
	}

	private int left() {
		return getX() + MARGIN + 24 + LABEL;
	}

	private int right() {
		return getRight() - MARGIN;
	}

	private int x(double second, ReplayInfo info) {
		return left() + 4 + (int) Math.round(Math.min(second, info.seconds()) / info.seconds() * (right() - left() - 8));
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		seek(event);
	}

	@Override
	protected void onDrag(MouseButtonEvent event, double deltaX, double deltaY) {
		seek(event);
	}

	private void seek(MouseButtonEvent event) {
		ReplayWorld.current().ifPresent(replay ->
				editor.browse((event.x() - left() - 4) / (right() - left() - 8) * replay.info().seconds()));
	}

	@Override
	public void playDownSound(SoundManager sounds) {
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
