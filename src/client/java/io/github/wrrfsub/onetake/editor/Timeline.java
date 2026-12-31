package io.github.wrrfsub.onetake.editor;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;

import io.github.wrrfsub.onetake.project.Key;
import io.github.wrrfsub.onetake.project.Project;
import io.github.wrrfsub.onetake.project.Shot;
import io.github.wrrfsub.onetake.video.Music;

/** The shots with their keyframes, and the music under them. */
final class Timeline extends AbstractWidget {
	static final int HEIGHT = 158;
	private static final int RULER = 22;
	private static final int SHOTS = 68;
	private static final int MUSIC = 44;
	private static final int MARGIN = 16;
	private static final int EDGE = 7;
	private static final int KEY = 5;
	private static final int SNAP = 8;
	private static final int DRAG_START = 4;
	private static final double SHORTEST_VIEW = 6;
	private static final double MAX_ZOOM = 40;
	private static final double[] RULER_STEPS = {0.1, 0.25, 0.5, 1, 2, 5, 10, 30, 60, 120};
	private static final int RULER_SPACING = 80;

	private enum Drag {
		NONE, PLAYHEAD, KEY, SHOT, LENGTH, MUSIC
	}

	private final Editor editor;
	private final Overlay overlay;
	private final Smooth zoom = new Smooth(0.18, 1);
	private final Smooth scroll = new Smooth(0.18, 0);
	private double wantedZoom = 1;
	private double wantedScroll;
	private double zoomAnchor;
	private Drag drag = Drag.NONE;
	private int dragShot;
	private int dragKey;
	private double dragStart;
	private double dragValue;

	Timeline(Editor editor, Overlay overlay) {
		super(0, 0, 0, 0, Component.translatable("onetake.editor.timeline"));
		this.editor = editor;
		this.overlay = overlay;
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		double anchor = second(zoomAnchor);
		zoom.follow(wantedZoom);

		if (zoom.value() != wantedZoom) {
			wantedScroll = anchor - (zoomAnchor - getX() - MARGIN) / pixelsPerSecond();
			scroll.jump(wantedScroll);
		}

		keepInView();
		scroll.follow(wantedScroll);
		graphics.fill(getX(), getY(), getRight(), getBottom(), Theme.BACKGROUND);
		graphics.enableScissor(getX(), getY(), getRight(), getBottom());
		drawRuler(graphics);
		drawMusic(graphics);
		Project project = editor.project();

		if (project.shots().isEmpty()) {
			Paint.rounded(graphics, x(0), shotsTop(), width - 2 * MARGIN, SHOTS, Theme.RADIUS, Theme.PANEL);
			Paint.text(graphics, Type.TEXT, Component.translatable("onetake.editor.no_shots"), x(0) + 14, shotsTop() + SHOTS / 2, Theme.FAINT);
		}

		for (int i = 0; i < project.shots().size(); i++) {
			drawShot(graphics, project, i, mouseX, mouseY);
		}

		int playhead = x(editor.playhead());
		graphics.fill(playhead, getY() + 6, playhead + 1, getBottom(), Theme.ACCENT);
		Paint.rounded(graphics, playhead - 4, getY() + 3, 9, 12, 4, Theme.ACCENT);

		if (drag == Drag.PLAYHEAD || drag == Drag.KEY) {
			String time = String.format(Locale.ROOT, "%.2f", editor.playhead());
			int labelWidth = Type.SMALL.width(time) + 12;
			Paint.rounded(graphics, playhead + 9, getY() + 2, labelWidth, 16, 5, Theme.ACCENT);
			Paint.text(graphics, Type.SMALL, time, playhead + 15, getY() + 10, Theme.TEXT);
		}

		graphics.disableScissor();
	}

	private void drawRuler(GuiGraphicsExtractor graphics) {
		double step = RULER_STEPS[RULER_STEPS.length - 1];

		for (double candidate : RULER_STEPS) {
			if (candidate * pixelsPerSecond() >= RULER_SPACING) {
				step = candidate;
				break;
			}
		}

		for (int i = (int) Math.max(0, scroll.value() / step); x(i * step) < getRight(); i++) {
			int x = x(i * step);
			graphics.fill(x, getY() + RULER - 5, x + 1, getY() + RULER, Theme.FAINT);
			Paint.text(graphics, Type.SMALL, String.format(Locale.ROOT, step < 1 ? "%.1fs" : "%.0fs", i * step), x + 5, getY() + RULER / 2, Theme.FAINT);

			for (int part = 1; part < 5; part++) {
				int small = x((i + part / 5.0) * step);
				graphics.fill(small, getY() + RULER - 3, small + 1, getY() + RULER, Theme.LINE);
			}
		}
	}

	private void drawShot(GuiGraphicsExtractor graphics, Project project, int index, int mouseX, int mouseY) {
		Shot shot = project.shots().get(index);
		int left = x(project.startOf(index));
		int right = x(project.startOf(index) + shot.seconds()) - 2;
		int top = shotsTop();

		if (right < getX() || left > getRight()) {
			return;
		}

		boolean selected = index == editor.selectedShot();
		boolean hovered = isHovered() && mouseX >= left && mouseX <= right && mouseY >= top && mouseY < top + SHOTS;
		int back = selected ? Theme.SHOT_SELECTED : hovered ? Paint.mixed(Theme.SHOT, Theme.SHOT_SELECTED, 0.4) : Theme.SHOT;

		if (selected) {
			Paint.framed(graphics, left, top, right - left, SHOTS, Theme.RADIUS + 1, back, 0xFF8E8AA8);
		} else {
			Paint.rounded(graphics, left, top, right - left, SHOTS, Theme.RADIUS + 1, back);
		}

		String length = String.format(Locale.ROOT, "%.1fs", shot.seconds());
		boolean roomy = right - left > Type.TEXT.width(shot.name()) + Type.SMALL.width(length) + 48;
		String name = Paint.shorten(Type.TEXT, shot.name(), right - left - 28 - (roomy ? Type.SMALL.width(length) + 12 : 0));

		if (right - left > 40) {
			Paint.dot(graphics, left + 9, top + 15, 6, editor.isFilmed(shot) ? Theme.GOOD : Theme.FAINT);
			Paint.text(graphics, Type.TEXT, name, left + 21, top + 15, Theme.TEXT);
		}

		if (roomy) {
			Paint.text(graphics, Type.SMALL, length, right - 9 - Type.SMALL.width(length), top + 15, Theme.MUTED);
		}

		if (hovered && !selected || selected) {
			graphics.fill(right - 4, top + 12, right - 3, top + SHOTS - 12, Theme.FAINT);
		}

		int line = keysY();
		graphics.fill(left + 9, line, right - 9, line + 1, 0xFF4B4B5C);

		for (int i = 0; i < shot.keys().size(); i++) {
			int x = keyX(project, index, i);
			boolean lit = selected && i == editor.selectedKey();
			boolean pointed = isHovered() && Math.abs(mouseX - x) <= KEY && Math.abs(mouseY - line) <= KEY + 1;
			drawKey(graphics, x, line, lit || pointed ? KEY + 1 : KEY, lit ? Theme.ACCENT : pointed ? 0xFFFFFFFF : 0xFFCBC7D6);
		}
	}

	private static void drawKey(GuiGraphicsExtractor graphics, int x, int y, int size, int color) {
		for (int row = -size; row <= size; row++) {
			int half = size - Math.abs(row);
			graphics.fill(x - half, y + row, x + half + 1, y + row + 1, color);
		}
	}

	private void drawMusic(GuiGraphicsExtractor graphics) {
		Project project = editor.project();
		int top = musicTop();
		int start = Math.max(getX(), x(0));

		if (project.music() == null) {
			Paint.rounded(graphics, start, top, getRight() - MARGIN - start, MUSIC, Theme.RADIUS, Theme.PANEL);
			Paint.icon(graphics, Icon.MUSIC, start + 11, top + MUSIC / 2, Theme.FAINT);
			Paint.text(graphics, Type.SMALL, Component.translatable("onetake.editor.silent"), start + 34, top + MUSIC / 2, Theme.FAINT);
			return;
		}

		int end = Math.max(start, x(project.seconds()));
		Paint.rounded(graphics, start, top, end - start, MUSIC, Theme.RADIUS, Theme.PANEL);
		editor.music().ifPresent(heard -> drawWave(graphics, heard, project.musicStart(), start, end, top + 2, top + MUSIC - 2));
		Paint.text(graphics, Type.SMALL, project.music(), start + 10, top + 11, Theme.TEXT);
	}

	private void drawWave(GuiGraphicsExtractor graphics, Music music, double musicStart, int start, int end, int top, int bottom) {
		List<Integer> wave = music.wave();
		int middle = (top + bottom) / 2 + 3;

		for (int x = start; x < Math.min(end, getRight()); x += 3) {
			int index = (int) ((second(x) + musicStart) / Music.WAVE_STEP);

			if (index >= 0 && index < wave.size()) {
				int height = Math.max(1, wave.get(index) * (bottom - top - 10) / 18);
				graphics.fill(x, middle - height, x + 2, middle + height, Theme.WAVE);
			}
		}

		if (music.beat().isPresent() && music.beat().getAsDouble() * pixelsPerSecond() > 8) {
			double beat = music.beat().getAsDouble();

			for (int i = (int) Math.ceil((musicStart - music.firstBeat()) / beat); ; i++) {
				int x = x(music.firstBeat() + i * beat - musicStart);

				if (x >= Math.min(end, getRight())) {
					break;
				}

				graphics.fill(x, bottom - (i % 4 == 0 ? 8 : 4), x + 1, bottom, i % 4 == 0 ? 0xB0F1EEE8 : 0x60F1EEE8);
			}
		}
	}

	/** Opens the menu for what is under the mouse. */
	void openMenu(MouseButtonEvent event) {
		Project project = editor.project();
		Menu menu = new Menu().at((int) event.x(), (int) event.y());
		drag = Drag.NONE;

		for (int i = project.shots().size() - 1; i >= 0; i--) {
			if (event.y() < shotsTop() || event.y() >= shotsTop() + SHOTS || !startDrag(event, project, i)) {
				continue;
			}

			boolean isKey = drag == Drag.KEY;
			drag = Drag.NONE;

			if (isKey) {
				int key = editor.selectedKey();
				int shot = i;
				menu.heading(Component.translatable("onetake.editor.keyframe_number", key + 1))
						.action(Icon.KEYFRAME, text("use_view"), "K", editor::useView)
						.action(Icon.TRASH, text("delete_keyframe"), "Del", project.shots().get(shot).keys().size() < 2 ? null : editor::delete);
			} else {
				menu.heading(Component.literal(project.shots().get(i).name()))
						.action(Icon.SCISSORS, text("split"), "X", editor::split)
						.action(Icon.COPY, text("duplicate"), "Ctrl+D", editor::duplicate)
						.divider()
						.action(Icon.TRASH, text("delete_shot"), "Del", editor::delete);
			}

			overlay.open(menu);
			return;
		}

		editor.seek(second(event.x()));
		menu.action(Icon.PLUS, text("new_shot"), "N", editor::addShot)
				.action(Icon.KEYFRAME, text("keyframe"), "K", editor::setKeyframe);
		overlay.open(menu);
	}

	private static Component text(String key) {
		return Component.translatable("onetake.editor." + key);
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		Project project = editor.project();
		drag = Drag.PLAYHEAD;
		dragStart = event.x();

		if (event.y() >= musicTop() && project.music() != null) {
			drag = Drag.MUSIC;
			dragValue = project.musicStart();
			return;
		}

		if (event.y() < shotsTop() || event.y() >= shotsTop() + SHOTS) {
			editor.seek(second(event.x()));
			return;
		}

		for (int i = project.shots().size() - 1; i >= 0; i--) {
			if (startDrag(event, project, i)) {
				return;
			}
		}

		editor.select(-1);
		editor.seek(second(event.x()));
	}

	private boolean startDrag(MouseButtonEvent event, Project project, int index) {
		Shot shot = project.shots().get(index);
		double start = project.startOf(index);
		dragShot = index;

		for (int i = shot.keys().size() - 1; i >= 0; i--) {
			if (Math.abs(event.x() - keyX(project, index, i)) <= KEY + 1 && Math.abs(event.y() - keysY()) <= KEY + 2) {
				drag = Drag.KEY;
				dragKey = i;
				editor.selectKey(index, i);
				return true;
			}
		}

		if (Math.abs(event.x() - x(start + shot.seconds())) <= EDGE) {
			drag = Drag.LENGTH;
			editor.select(index);
			return true;
		}

		if (event.x() >= x(start) && event.x() < x(start + shot.seconds())) {
			drag = Drag.SHOT;
			editor.seek(second(event.x()));
			editor.select(index);
			return true;
		}

		return false;
	}

	@Override
	protected void onDrag(MouseButtonEvent event, double deltaX, double deltaY) {
		Project project = editor.project();

		if (drag != Drag.PLAYHEAD && drag != Drag.MUSIC && dragShot >= project.shots().size()) {
			drag = Drag.NONE;
		}

		switch (drag) {
			case PLAYHEAD -> editor.seek(second(event.x()));
			case MUSIC -> editor.workspace().drag(old -> old.withMusic(old.music(),
					Math.max(0, dragValue - (event.x() - dragStart) / pixelsPerSecond())));
			case LENGTH -> {
				double start = project.startOf(dragShot);
				double end = snap(second(event.x()));
				editor.dragShot(dragShot, shot -> shot.lasting(end - start));
			}
			case KEY -> {
				double at = second(event.x()) - project.startOf(dragShot);
				editor.dragShot(dragShot, shot -> dragKey < shot.keys().size() ? shot.withKeyAt(dragKey, at) : shot);
			}
			case SHOT -> moveShot(event.x());
			case NONE -> {
			}
		}
	}

	private void moveShot(double mouseX) {
		if (Math.abs(mouseX - dragStart) < DRAG_START) {
			return;
		}

		Project project = editor.project();
		int wanted = project.at(Math.max(0, second(mouseX))).map(Project.Moment::index).orElse(dragShot);

		if (wanted == dragShot) {
			return;
		}

		Shot shot = project.shots().get(dragShot);
		double start = project.startOf(wanted);
		double neighbor = project.shots().get(wanted).seconds();
		boolean fits = wanted > dragShot
				? second(mouseX) > start + neighbor - shot.seconds()
				: second(mouseX) < start + shot.seconds();

		if (fits) {
			editor.workspace().drag(old -> old.withShotAt(wanted, shot));
			dragShot = wanted;
		}
	}

	@Override
	public void onRelease(MouseButtonEvent event) {
		editor.workspace().finishDrag();

		if (drag == Drag.KEY && dragShot < editor.project().shots().size()) {
			editor.selectKey(dragShot, Math.min(dragKey, editor.project().shots().get(dragShot).keys().size() - 1));
		}

		drag = Drag.NONE;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (Minecraft.getInstance().hasShiftDown() || scrollX != 0) {
			wantedScroll -= (scrollX + scrollY) * 80 / pixelsPerSecond();
		} else {
			zoomAnchor = mouseX;
			wantedZoom = Math.clamp(wantedZoom * Math.pow(1.25, scrollY), 1, MAX_ZOOM);
		}

		return true;
	}

	@Override
	public void playDownSound(SoundManager sounds) {
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}

	/** Cuts jump to the beat of the music when they come close. */
	private double snap(double second) {
		Optional<Music> music = editor.music();

		if (music.isEmpty() || music.get().beat().isEmpty()) {
			return second;
		}

		double beat = music.get().beat().getAsDouble();
		double offset = music.get().firstBeat() - editor.project().musicStart();
		double nearest = Math.round((second - offset) / beat) * beat + offset;
		return Math.abs(nearest - second) * pixelsPerSecond() <= SNAP ? nearest : second;
	}

	private void keepInView() {
		double visible = (width - 2 * MARGIN) / pixelsPerSecond();

		if (editor.isPlaying() && (editor.playhead() > wantedScroll + visible || editor.playhead() < wantedScroll)) {
			wantedScroll = editor.playhead();
		}

		wantedScroll = Math.clamp(wantedScroll, 0, Math.max(0, length() - visible));
	}

	private double length() {
		return Math.max(SHORTEST_VIEW, editor.project().seconds() * 1.08);
	}

	private double pixelsPerSecond() {
		return (width - 2 * MARGIN) / length() * zoom.value();
	}

	private int x(double second) {
		return getX() + MARGIN + (int) Math.round((second - scroll.value()) * pixelsPerSecond());
	}

	private double second(double x) {
		return scroll.value() + (x - getX() - MARGIN) / pixelsPerSecond();
	}

	private int keyX(Project project, int shot, int key) {
		Key keyframe = project.shots().get(shot).keys().get(key);
		int left = x(project.startOf(shot)) + KEY + 5;
		int right = x(project.startOf(shot) + project.shots().get(shot).seconds()) - KEY - 7;
		return Math.clamp(x(project.startOf(shot) + keyframe.at()), left, Math.max(left, right));
	}

	private int shotsTop() {
		return getY() + RULER + 6;
	}

	private int keysY() {
		return shotsTop() + SHOTS - 22;
	}

	private int musicTop() {
		return shotsTop() + SHOTS + 6;
	}
}
