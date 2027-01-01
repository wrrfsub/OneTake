package io.github.wrrfsub.onetake.editor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.stream.DoubleStream;
import java.util.stream.IntStream;

import com.mojang.blaze3d.platform.cursor.CursorType;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;

import io.github.wrrfsub.onetake.project.Burst;
import io.github.wrrfsub.onetake.project.Effects;
import io.github.wrrfsub.onetake.project.Key;
import io.github.wrrfsub.onetake.project.Pace;
import io.github.wrrfsub.onetake.project.Project;
import io.github.wrrfsub.onetake.project.Shot;
import io.github.wrrfsub.onetake.project.Sound;
import io.github.wrrfsub.onetake.project.Text;
import io.github.wrrfsub.onetake.project.Transition;
import io.github.wrrfsub.onetake.video.Music;

/** The whole video from left to right: texts, shots with their keyframes, sounds and effects, and the music. */
final class Timeline extends AbstractWidget {
	static final int LOWEST = 190;
	static final int HEAD = 96;
	private static final int RULER = 24;
	private static final int LANE = 20;
	private static final int GAP = 4;
	private static final int MUSIC = 34;
	private static final int MARGIN = 12;
	private static final int EDGE = 6;
	private static final int KEY = 5;
	private static final int BADGE = 18;
	private static final int SNAP = 7;
	private static final int DRAG_START = 4;
	private static final int SCROLL_ZONE = 30;
	private static final int SCROLL_SPEED = 10;
	private static final double SOUND_SECONDS = 0.6;
	private static final double RISER_SECONDS = 2;
	private static final double[] RULER_STEPS = {0.1, 0.25, 0.5, 1, 2, 5, 10, 30, 60, 120};
	private static final int RULER_SPACING = 80;

	/** Something on the timeline that can be clicked or moved. */
	private enum Kind {
		SHOT, START, END, CUT, KEY, TEXT, TEXT_START, TEXT_END, ADD_TEXT, SOUND, ADD_SOUND, BURST, MUSIC, ADD_MUSIC, NOTHING
	}

	/** @param index of the keyframe or the effect in the shot */
	private record Spot(Kind kind, int shot, int index, Area area) {
		private static final Spot NOWHERE = new Spot(Kind.NOTHING, -1, -1, new Area(0, 0, 0, 0));

		private boolean is(Kind kind, int shot) {
			return this.kind == kind && this.shot == shot;
		}
	}

	private final Editor editor;
	private final Overlay overlay;
	private final Filmstrips strips;
	private final Runnable writeText;
	private final Runnable chooseMusic;
	private final TimeScale scale = new TimeScale();
	private final List<Spot> spots = new ArrayList<>();
	private Spot hovered = Spot.NOWHERE;
	private Spot dragged = Spot.NOWHERE;
	private boolean scrubbing;
	private boolean moving;
	private double dragStart;
	private double mouseX;
	private double valueBefore;
	private Shot shotBefore;
	private double snapped = -1;

	/**
	 * @param writeText lets the player type the text of the selected shot
	 * @param chooseMusic opens the list of songs
	 */
	Timeline(Editor editor, Overlay overlay, Filmstrips strips, Runnable writeText, Runnable chooseMusic) {
		super(0, 0, 0, 0, Component.translatable("onetake.editor.timeline"));
		this.editor = editor;
		this.overlay = overlay;
		this.strips = strips;
		this.writeText = writeText;
		this.chooseMusic = chooseMusic;
	}

	TimeScale scale() {
		return scale;
	}

	boolean isDragging() {
		return scrubbing || dragged != Spot.NOWHERE;
	}

	@Override
	protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		Project project = editor.project();

		if (isDragging()) {
			scrollAtTheEdges();
		} else if (editor.isPlaying()) {
			scale.keepVisible(editor.playhead());
		}

		scale.update(left(), getRight() - MARGIN - left(), project.seconds());
		spots.clear();
		graphics.fill(getX(), getY(), getRight(), getBottom(), Theme.BACKGROUND);
		drawHead(graphics);
		graphics.enableScissor(getX() + HEAD, getY(), getRight(), getBottom());
		drawRuler(graphics, project);

		for (int i = 0; i < project.shots().size(); i++) {
			if (x(project.startOf(i + 1)) >= getX() + HEAD && x(project.startOf(i)) <= getRight()) {
				drawText(graphics, project, i);
				drawShot(graphics, project, i);
				drawEffects(graphics, project, i);
			}
		}

		for (int i = 1; i < project.shots().size(); i++) {
			drawCut(graphics, project, i);
		}

		if (project.shots().isEmpty()) {
			int start = x(0);
			Paint.rounded(graphics, start, shotsTop(), getRight() - MARGIN - start, shotsHeight(), Theme.RADIUS, Theme.PANEL);
			Paint.text(graphics, Type.TEXT, text("no_shots"), start + 14, shotsTop() + shotsHeight() / 2, Theme.FAINT);
		}

		drawMusic(graphics, project);

		if (moving && dragged.kind() == Kind.SHOT) {
			drawMovedShots(graphics, project);
		}

		drawPlayhead(graphics);
		graphics.disableScissor();
		hovered = isHovered() && !isDragging() ? spotAt(mouseX, mouseY) : Spot.NOWHERE;
		showCursor(graphics);
		explain();
	}

	private void drawHead(GuiGraphicsExtractor graphics) {
		drawName(graphics, Icon.TEXT, "text", textTop() + LANE / 2);
		drawName(graphics, Icon.FILM, "shots", shotsTop() + shotsHeight() / 2);
		drawName(graphics, Icon.SPARKLES, "effects", effectsTop() + LANE / 2);
		drawName(graphics, Icon.MUSIC, "music", musicTop() + MUSIC / 2);
		graphics.fill(getX() + HEAD - 1, getY(), getX() + HEAD, getBottom(), Theme.LINE);
	}

	private void drawName(GuiGraphicsExtractor graphics, Icon icon, String name, int middle) {
		Paint.icon(graphics, icon, getX() + 12, middle, Theme.FAINT);
		Paint.text(graphics, Type.SMALL, text(name), getX() + 35, middle, Theme.MUTED);
	}

	private void drawRuler(GuiGraphicsExtractor graphics, Project project) {
		double step = DoubleStream.of(RULER_STEPS).filter(candidate -> candidate * scale.pixelsPerSecond() >= RULER_SPACING).findFirst()
				.orElse(RULER_STEPS[RULER_STEPS.length - 1]);

		for (int i = (int) Math.max(0, scale.start() / step); x(i * step) < getRight(); i++) {
			int x = x(i * step);
			graphics.fill(x, getY() + RULER - 6, x + 1, getY() + RULER, Theme.FAINT);
			Paint.text(graphics, Type.SMALL, String.format(Locale.ROOT, step < 1 ? "%.2fs" : "%.0fs", i * step), x + 5, getY() + RULER / 2, Theme.FAINT);

			for (int part = 1; part < 5; part++) {
				int small = x((i + part / 5.0) * step);
				graphics.fill(small, getY() + RULER - 3, small + 1, getY() + RULER, Theme.LINE);
			}
		}

		for (double marker : project.markers()) {
			int x = x(marker);
			graphics.fill(x, getY() + 4, x + 1, getBottom(), Paint.faded(Theme.MARKER, 0.45));
			Paint.rounded(graphics, x, getY() + 4, 9, 8, 2, Theme.MARKER);
		}
	}

	private void drawText(GuiGraphicsExtractor graphics, Project project, int index) {
		Shot shot = project.shots().get(index);
		Text written = shot.effects().text();
		double start = project.startOf(index);

		if (written.isEmpty() && shot.picture() == null) {
			Area area = new Area(x(start), textTop(), x(start + shot.seconds()) - x(start) - 2, LANE);

			if (hovered.is(Kind.ADD_TEXT, index) && area.width() > 24) {
				drawOffer(graphics, area, "add_text");
			}

			spots.add(new Spot(Kind.ADD_TEXT, index, -1, area));
			return;
		}

		int left = x(start + written.startIn(shot.seconds()));
		Area area = new Area(left, textTop(), Math.max(6, x(start + written.endIn(shot.seconds())) - left - 2), LANE);
		String words = written.title() != null ? written.title() : written.subtitle() != null ? written.subtitle() : shot.picture();
		drawClip(graphics, area, written.isEmpty() ? Icon.IMAGE : null, words, Theme.TEXT_CLIP, isLit(Kind.TEXT, index));
		spots.add(new Spot(Kind.TEXT, index, -1, area));
		addEdges(Kind.TEXT_START, Kind.TEXT_END, index, area);
	}

	private void drawClip(GuiGraphicsExtractor graphics, Area area, Icon icon, String label, int color, boolean lit) {
		Paint.rounded(graphics, area.x(), area.y(), area.width(), area.height(), 4, lit ? Paint.mixed(color, 0xFFFFFFFF, 0.14) : color);
		int x = area.x() + 7;

		if (icon != null && area.width() > 26) {
			Paint.icon(graphics, icon, x - 2, area.y() + area.height() / 2, 0xD0FFFFFF);
			x += 17;
		}

		if (area.right() - x > 18) {
			Paint.text(graphics, Type.SMALL, Paint.shorten(Type.SMALL, label, area.right() - x - 5), x, area.y() + area.height() / 2, Theme.TEXT);
		}
	}

	private static void drawOffer(GuiGraphicsExtractor graphics, Area area, String label) {
		Paint.rounded(graphics, area.x(), area.y(), area.width(), area.height(), 4, Theme.RAISED);
		Paint.text(graphics, Type.SMALL, Paint.shorten(Type.SMALL, "+ " + text(label).getString(), area.width() - 10), area.x() + 7, area.y() + area.height() / 2, Theme.MUTED);
	}

	/** Whether something is under the mouse, or is being moved. */
	private boolean isLit(Kind kind, int shot) {
		return hovered.is(kind, shot) || dragged.is(kind, shot);
	}

	private void addEdges(Kind start, Kind end, int shot, Area area) {
		int reach = Math.min(EDGE, area.width() / 4);
		spots.add(new Spot(start, shot, -1, new Area(area.x() - 1, area.y(), reach + 1, area.height())));
		spots.add(new Spot(end, shot, -1, new Area(area.right() - reach, area.y(), reach + 2, area.height())));
	}

	private void drawShot(GuiGraphicsExtractor graphics, Project project, int index) {
		Shot shot = project.shots().get(index);
		int left = x(project.startOf(index));
		Area area = new Area(left, shotsTop(), Math.max(3, x(project.startOf(index + 1)) - 2 - left), shotsHeight());
		boolean selected = editor.isSelected(shot);
		graphics.fill(area.x(), area.y(), area.right(), area.bottom(), Theme.SHOT);
		strips.draw(graphics, shot, area, getX() + HEAD, getRight());
		graphics.fillGradient(area.x(), area.y(), area.right(), area.y() + 30, 0xD0101014, 0x00101014);
		graphics.fillGradient(area.x(), area.bottom() - 34, area.right(), area.bottom(), 0x00101014, 0xE0101014);

		if (isLit(Kind.SHOT, index) && !selected) {
			graphics.fill(area.x(), area.y(), area.right(), area.bottom(), 0x18FFFFFF);
		}

		Paint.cutCorners(graphics, area, Theme.RADIUS, Theme.BACKGROUND);

		if (selected) {
			Paint.outlined(graphics, area, index == editor.selectedShot() ? Theme.ACCENT : Theme.ACCENT_HOVERED);
		}

		drawLabels(graphics, shot, area);
		spots.add(new Spot(Kind.SHOT, index, -1, area));
		addEdges(Kind.START, Kind.END, index, area);
		int line = keysY();
		graphics.fill(area.x() + 9, line, area.right() - 9, line + 1, 0x90CBC7D6);

		for (int i = 0; i < shot.keys().size(); i++) {
			int x = keyX(project, index, i);
			boolean lit = index == editor.selectedShot() && i == editor.selectedKey();
			boolean pointed = hovered.is(Kind.KEY, index) && hovered.index() == i;
			drawKey(graphics, x, line, KEY + 2, 0xC0101014);
			drawKey(graphics, x, line, lit || pointed ? KEY + 1 : KEY, lit ? Theme.ACCENT : pointed ? 0xFFFFFFFF : 0xFFCBC7D6);
			spots.add(new Spot(Kind.KEY, index, i, new Area(x - KEY - 1, line - KEY - 2, 2 * KEY + 3, 2 * KEY + 5)));
		}
	}

	private void drawLabels(GuiGraphicsExtractor graphics, Shot shot, Area area) {
		if (area.width() < 40) {
			return;
		}

		int middle = area.y() + 12;
		int right = area.right() - 8;
		String length = String.format(Locale.ROOT, "%.1fs", shot.seconds());
		List<String> details = new ArrayList<>(List.of(length));
		Pace pace = shot.effects().pace();

		if (!pace.equals(Pace.NORMAL)) {
			details.add(pace.isSteady() ? speed(pace.start()) : speed(pace.start()) + " > " + speed(pace.end()));
		}

		for (String detail : details) {
			int width = Type.SMALL.width(detail);

			if (right - width > area.x() + 21 + Math.min(70, Type.TEXT.width(shot.name()))) {
				Paint.text(graphics, Type.SMALL, detail, right - width, middle, detail.equals(length) ? Theme.TEXT : Theme.BUSY);
				right -= width + 9;
			}
		}

		Paint.dot(graphics, area.x() + 8, middle, 6, editor.isFilmed(shot) ? Theme.GOOD : Theme.MUTED);
		Paint.text(graphics, Type.TEXT, Paint.shorten(Type.TEXT, shot.name(), right - area.x() - 20), area.x() + 20, middle, Theme.TEXT);
	}

	private static String speed(double speed) {
		return String.format(Locale.ROOT, speed == Math.rint(speed) ? "%.0fx" : "%.1fx", speed);
	}

	private static void drawKey(GuiGraphicsExtractor graphics, int x, int y, int size, int color) {
		for (int row = -size; row <= size; row++) {
			int half = size - Math.abs(row);
			graphics.fill(x - half, y + row, x + half + 1, y + row + 1, color);
		}
	}

	/** How a shot starts, between it and the one before. Hard cuts only show up under the mouse. */
	private void drawCut(GuiGraphicsExtractor graphics, Project project, int index) {
		int x = x(project.startOf(index)) - 1;
		Transition transition = project.shots().get(index).effects().transition();
		boolean roomy = Math.min(x - x(project.startOf(index - 1)), x(project.startOf(index + 1)) - x) > 2 * BADGE;
		boolean near = hovered.is(Kind.CUT, index);

		if (!roomy || moving) {
			return;
		}

		Area area = new Area(x - BADGE / 2, shotsTop() + (shotsHeight() - BADGE) / 2, BADGE, BADGE);
		spots.add(new Spot(Kind.CUT, index, -1, area));

		if (transition != Transition.CUT || near) {
			Paint.framed(graphics, area.x(), area.y(), BADGE, BADGE, 5, near ? Theme.HOVERED : Theme.PANEL, Theme.MUTED);
			Paint.icon(graphics, icon(transition), area.x() + 1, area.y() + BADGE / 2, Theme.TEXT);
		}
	}

	private static Icon icon(Transition transition) {
		return switch (transition) {
			case CUT -> Icon.PLUS;
			case BLACK -> Icon.STOP;
			case FLASH -> Icon.BOLT;
			case DISSOLVE -> Icon.BLEND;
			case ZOOM -> Icon.ZOOM_IN;
		};
	}

	private void drawEffects(GuiGraphicsExtractor graphics, Project project, int index) {
		Shot shot = project.shots().get(index);
		Sound sound = shot.effects().sound();
		int start = x(project.startOf(index));
		int next = x(project.startOf(index + 1)) - 2;

		if (sound != Sound.NONE) {
			String name = text("sound." + sound.name().toLowerCase(Locale.ROOT)).getString();
			int needed = Type.SMALL.width(name) + 30;
			Area area = sound == Sound.RISER && index > 0
					? new Area(x(project.startOf(index) - RISER_SECONDS), effectsTop(), start - 2 - x(project.startOf(index) - RISER_SECONDS), LANE)
					: new Area(start, effectsTop(), Math.min(next - start, Math.max(needed, x(project.startOf(index) + SOUND_SECONDS) - start)), LANE);
			drawClip(graphics, area, Icon.VOLUME, name, Theme.SOUND_CLIP, isLit(Kind.SOUND, index));
			spots.add(new Spot(Kind.SOUND, index, -1, area));
		} else {
			Area area = new Area(start, effectsTop(), Math.min(next - start, 70), LANE);

			if (hovered.is(Kind.ADD_SOUND, index) && area.width() > 24) {
				drawOffer(graphics, area, "sound");
			}

			spots.add(new Spot(Kind.ADD_SOUND, index, -1, area));
		}

		List<Burst> bursts = shot.effects().bursts();

		for (int i = 0; i < bursts.size(); i++) {
			int x = x(project.startOf(index) + bursts.get(i).at());
			boolean lit = (hovered.is(Kind.BURST, index) && hovered.index() == i) || (dragged.is(Kind.BURST, index) && dragged.index() == i);
			drawKey(graphics, x, effectsTop() + LANE / 2, lit ? 7 : 6, Theme.BACKGROUND);
			drawKey(graphics, x, effectsTop() + LANE / 2, lit ? 6 : 5, color(bursts.get(i).kind()));
			spots.add(new Spot(Kind.BURST, index, i, new Area(x - 6, effectsTop(), 13, LANE)));
		}
	}

	private static int color(Burst.Kind kind) {
		return switch (kind) {
			case FIREWORK -> 0xFFFF7AC6;
			case LIGHTNING -> 0xFF9CC9FF;
			case EXPLOSION -> 0xFFFF8A3D;
			case MAGIC -> 0xFFB98CFF;
			case HEARTS -> 0xFFFF5D6C;
			case SMOKE -> 0xFFB0AEBC;
		};
	}

	private void drawMusic(GuiGraphicsExtractor graphics, Project project) {
		int top = musicTop();
		int start = Math.max(getX() + HEAD, x(0));
		int end = project.music() == null ? getRight() - MARGIN : x(project.seconds());
		Area area = new Area(start, top, Math.max(0, end - start), MUSIC);
		boolean lit = isLit(Kind.MUSIC, 0) || isLit(Kind.ADD_MUSIC, 0);
		Paint.rounded(graphics, area.x(), top, area.width(), MUSIC, Theme.RADIUS, project.music() == null ? lit ? Theme.RAISED : Theme.PANEL : Theme.MUSIC_CLIP);

		if (project.music() == null) {
			Paint.text(graphics, Type.SMALL, "+ " + text("music").getString(), start + 10, top + MUSIC / 2, lit ? Theme.MUTED : Theme.FAINT);
			spots.add(new Spot(Kind.ADD_MUSIC, 0, -1, area));
			return;
		}

		editor.music().ifPresent(heard -> drawWave(graphics, heard, project, start, end, top + 2, top + MUSIC - 2));
		Paint.text(graphics, Type.SMALL, Paint.shorten(Type.SMALL, project.music(), Math.max(0, area.width() - 16)), start + 8, top + 9, Theme.TEXT);
		spots.add(new Spot(Kind.MUSIC, 0, -1, area));
	}

	private void drawWave(GuiGraphicsExtractor graphics, Music music, Project project, int start, int end, int top, int bottom) {
		List<Integer> wave = music.wave();
		double loudness = Math.min(1, project.musicVolume());
		int middle = (top + bottom) / 2 + 2;

		for (int x = start; x < Math.min(end, getRight()); x += 3) {
			int index = (int) ((scale.second(x) + project.musicStart()) / Music.WAVE_STEP);

			if (index >= 0 && index < wave.size()) {
				int height = Math.max(1, (int) (wave.get(index) * loudness * (bottom - top - 6) / 18));
				graphics.fill(x, middle - height, x + 2, middle + height, Theme.WAVE);
			}
		}

		if (music.beat().isEmpty() || music.beat().getAsDouble() * scale.pixelsPerSecond() <= 8) {
			return;
		}

		double beat = music.beat().getAsDouble();
		double offset = music.firstBeat() - project.musicStart();

		for (int i = (int) Math.ceil(Math.max(-offset, scale.start() - offset) / beat); x(offset + i * beat) < Math.min(end, getRight()); i++) {
			boolean bar = i % 4 == 0;
			int x = x(offset + i * beat);
			graphics.fill(x, bottom - (bar ? 8 : 4), x + 1, bottom, bar ? 0xB0F1EEE8 : 0x60F1EEE8);
		}
	}

	/** The shots that are being moved stick to the mouse, and a line shows where they will be. */
	private void drawMovedShots(GuiGraphicsExtractor graphics, Project project) {
		List<Integer> moved = editor.selection();
		int line = x(project.startOf(placeAt(project, mouseX))) - 2;
		graphics.fill(line, shotsTop() - 3, line + 3, shotsTop() + shotsHeight() + 3, Theme.ACCENT);
		Shot first = project.shots().get(dragged.shot());
		int width = Math.clamp(dragged.area().width(), 60, 200);
		Area area = new Area((int) mouseX - width / 2, shotsTop() + 8, width, shotsHeight() - 16);
		graphics.fill(area.x(), area.y(), area.right(), area.bottom(), Theme.SHOT_SELECTED);
		strips.draw(graphics, first, area, getX() + HEAD, getRight());
		Paint.outlined(graphics, area, Theme.ACCENT);
		String label = moved.size() > 1 ? moved.size() + " " + text("shots").getString() : first.name();
		graphics.fillGradient(area.x() + 1, area.y() + 1, area.right() - 1, area.y() + 26, 0xE0101014, 0x00101014);
		Paint.text(graphics, Type.TEXT, Paint.shorten(Type.TEXT, label, width - 16), area.x() + 8, area.y() + 11, Theme.TEXT);
	}

	private void drawPlayhead(GuiGraphicsExtractor graphics) {
		if (isDragging() && snapped >= 0) {
			int x = x(snapped);
			graphics.fill(x, getY() + RULER, x + 1, getBottom(), Theme.SNAPPED);
		}

		int playhead = x(editor.playhead());
		graphics.fill(playhead, getY() + 6, playhead + 1, getBottom(), Theme.ACCENT);
		Paint.rounded(graphics, playhead - 4, getY() + 3, 9, 12, 4, Theme.ACCENT);

		if (scrubbing || dragged.kind() == Kind.KEY) {
			String time = String.format(Locale.ROOT, "%.2f", editor.playhead());
			Paint.rounded(graphics, playhead + 9, getY() + 2, Type.SMALL.width(time) + 12, 16, 5, Theme.ACCENT);
			Paint.text(graphics, Type.SMALL, time, playhead + 15, getY() + 10, Theme.TEXT);
		}
	}

	private void showCursor(GuiGraphicsExtractor graphics) {
		CursorType cursor = switch (isDragging() ? dragged.kind() : hovered.kind()) {
			case START, END, TEXT_START, TEXT_END -> CursorTypes.RESIZE_EW;
			case KEY, CUT, BURST, ADD_TEXT, SOUND, ADD_SOUND, ADD_MUSIC -> CursorTypes.POINTING_HAND;
			default -> null;
		};

		if (cursor != null && (isHovered() || isDragging())) {
			graphics.requestCursor(cursor);
		}
	}

	private void explain() {
		if (hovered.shot() < 0 || hovered.shot() >= editor.project().shots().size()) {
			return;
		}

		Effects effects = editor.project().shots().get(hovered.shot()).effects();
		Component explanation = switch (hovered.kind()) {
			case START -> text("drag_start");
			case END -> text("drag_end");
			case CUT -> Component.translatable("onetake.editor.starts_with", text("transition." + effects.transition().name().toLowerCase(Locale.ROOT)));
			case BURST -> hovered.index() < effects.bursts().size() ? text("bursts." + effects.bursts().get(hovered.index()).kind().name().toLowerCase(Locale.ROOT)) : null;
			default -> null;
		};

		if (explanation != null) {
			overlay.explain(hovered.kind().name() + hovered.shot() + "/" + hovered.index(), hovered.area(), explanation.getString(), "");
		}
	}

	private Spot spotAt(double x, double y) {
		if (x < getX() + HEAD) {
			return Spot.NOWHERE;
		}

		return spots.reversed().stream().filter(spot -> spot.area().contains(x, y)).findFirst().orElse(Spot.NOWHERE);
	}

	/** Opens the menu for what is under the mouse. */
	void openMenu(MouseButtonEvent event) {
		Project project = editor.project();
		Spot spot = spotAt(event.x(), event.y());
		Menu menu = new Menu().at((int) event.x(), (int) event.y());

		switch (spot.kind()) {
			case KEY -> {
				editor.selectKey(spot.shot(), spot.index());
				menu.heading(Component.translatable("onetake.editor.keyframe_number", spot.index() + 1))
						.action(Icon.KEYFRAME, text("use_view"), "K", editor::useView)
						.action(Icon.TRASH, text("delete_keyframe"), "Del", project.shots().get(spot.shot()).keys().size() < 2 ? null : editor::delete);
			}
			case SHOT, START, END -> fillShotMenu(menu, event, spot.shot());
			case CUT -> fillTransitions(menu, spot.shot());
			case TEXT, TEXT_START, TEXT_END -> {
				editor.select(spot.shot());
				menu.action(Icon.TEXT, text("edit_text"), "", writeText)
						.action(Icon.CLOCK, text("text_whole_shot"), "", () -> changeText(spot.shot(), old -> old.withTimes(null, null)))
						.divider().action(Icon.TRASH, text("remove"), "", () -> changeText(spot.shot(), old -> Text.NONE));
			}
			case SOUND, ADD_SOUND -> fillSounds(menu, spot.shot());
			case BURST -> menu.action(Icon.TRASH, text("remove"), "", () -> editor.changeShot(spot.shot(), old -> {
				List<Burst> bursts = new ArrayList<>(old.effects().bursts());
				bursts.remove(spot.index());
				return old.withEffects(old.effects().withBursts(bursts));
			}));
			case MUSIC -> menu.action(Icon.MUSIC, text("change_music"), "", chooseMusic)
					.action(Icon.DRUM, text("fit_to_beat"), "B", editor::fitToBeat)
					.divider().action(Icon.TRASH, text("remove"), "", () -> editor.useMusic(null));
			default -> {
				editor.seek(scale.second(event.x()));
				menu.action(Icon.PLUS, text("new_shot"), "N", editor::addShot)
						.action(Icon.PASTE, text("paste"), "Ctrl+V", editor.hasCopied() ? editor::paste : null)
						.action(Icon.FLAG, text("marker"), "M", editor::toggleMarker)
						.action(Icon.TRASH, text("remove_markers"), "", project.markers().isEmpty() ? null
								: () -> editor.workspace().change(old -> old.withMarkers(List.of())));
			}
		}

		overlay.open(menu);
	}

	private void fillShotMenu(Menu menu, MouseButtonEvent event, int shot) {
		Shot clicked = editor.project().shots().get(shot);

		if (!editor.isSelected(clicked)) {
			editor.seek(scale.second(event.x()));
			editor.select(shot);
		}

		int count = editor.selection().size();
		menu.heading(Component.literal(count > 1 ? count + " " + text("shots").getString() : clicked.name()))
				.action(Icon.SCISSORS, text("split"), "X", editor::split)
				.action(Icon.TRIM_START, text("trim_start"), "[", () -> editor.trim(true))
				.action(Icon.TRIM_END, text("trim_end"), "]", () -> editor.trim(false))
				.divider()
				.action(Icon.COPY, text("copy"), "Ctrl+C", editor::copy)
				.action(Icon.PASTE, text("paste"), "Ctrl+V", editor.hasCopied() ? editor::paste : null)
				.action(Icon.BRUSH, text("paste_style"), "Ctrl+Shift+V", editor.hasCopied() ? editor::pasteStyle : null)
				.action(Icon.LAYERS, text("duplicate"), "Ctrl+D", editor::duplicate)
				.divider()
				.action(Icon.TRASH, text("delete_shot"), "Del", editor::delete);
	}

	private void fillTransitions(Menu menu, int shot) {
		Transition current = editor.project().shots().get(shot).effects().transition();
		menu.heading(text("transition"));

		for (Transition transition : Transition.values()) {
			menu.choice(text("transition." + transition.name().toLowerCase(Locale.ROOT)), "", transition == current,
					() -> editor.changeShot(shot, old -> old.withEffects(old.effects().withTransition(transition))));
		}
	}

	private void fillSounds(Menu menu, int shot) {
		Sound current = editor.project().shots().get(shot).effects().sound();
		menu.heading(text("sound"));

		for (Sound sound : Sound.values()) {
			menu.choice(text("sound." + sound.name().toLowerCase(Locale.ROOT)), "", sound == current,
					() -> editor.changeShot(shot, old -> old.withEffects(old.effects().withSound(sound))));
		}
	}

	private void changeText(int shot, UnaryOperator<Text> change) {
		editor.changeShot(shot, old -> old.withEffects(old.effects().withText(change.apply(old.effects().text()))));
	}

	private static Component text(String key) {
		return Component.translatable("onetake.editor." + key);
	}

	@Override
	public void onClick(MouseButtonEvent event, boolean doubleClick) {
		Project project = editor.project();
		Spot spot = spotAt(event.x(), event.y());
		dragStart = event.x();
		mouseX = event.x();
		moving = false;
		snapped = -1;
		dragged = Spot.NOWHERE;

		switch (spot.kind()) {
			case KEY -> {
				editor.selectKey(spot.shot(), spot.index());
				dragged = spot;
			}
			case SHOT -> clickShot(event, spot, doubleClick);
			case START, END, TEXT, TEXT_START, TEXT_END -> {
				editor.select(spot.shot());
				shotBefore = project.shots().get(spot.shot());
				dragged = spot;

				if (doubleClick && spot.kind() == Kind.TEXT) {
					dragged = Spot.NOWHERE;
					writeText.run();
				}
			}
			case BURST -> {
				shotBefore = project.shots().get(spot.shot());
				dragged = spot;
			}
			case MUSIC -> {
				valueBefore = project.musicStart();
				dragged = spot;
			}
			case CUT -> openBelow(spot, menu -> fillTransitions(menu, spot.shot()));
			case SOUND, ADD_SOUND -> openBelow(spot, menu -> fillSounds(menu, spot.shot()));
			case ADD_TEXT -> {
				editor.seek(project.startOf(spot.shot()) + Math.min(1, project.shots().get(spot.shot()).seconds() / 2));
				editor.select(spot.shot());
				writeText.run();
			}
			case ADD_MUSIC -> chooseMusic.run();
			case NOTHING -> {
				if (event.x() >= getX() + HEAD) {
					scrubbing = true;
					editor.select(-1);
					editor.seek(snapToCuts(scale.second(event.x())));
				}
			}
		}
	}

	private void openBelow(Spot spot, Consumer<Menu> fill) {
		Menu menu = new Menu().above(spot.area().x(), spot.area().y() - 4);
		fill.accept(menu);
		overlay.open(menu);
	}

	private void clickShot(MouseButtonEvent event, Spot spot, boolean doubleClick) {
		Project project = editor.project();

		if (event.hasControlDownWithQuirk()) {
			editor.toggleSelected(spot.shot());
			return;
		}

		if (event.hasShiftDown()) {
			editor.selectTo(spot.shot());
			return;
		}

		if (doubleClick) {
			scale.show(project.startOf(spot.shot()), project.startOf(spot.shot() + 1));
			return;
		}

		editor.seek(scale.second(event.x()));

		if (!editor.isSelected(project.shots().get(spot.shot()))) {
			editor.select(spot.shot());
		}

		dragged = spot;
	}

	@Override
	protected void onDrag(MouseButtonEvent event, double deltaX, double deltaY) {
		mouseX = event.x();
		moveTo(event.x());
	}

	private void moveTo(double x) {
		Project project = editor.project();

		if (scrubbing) {
			editor.seek(snapToCuts(scale.second(x)));
			return;
		}

		if (dragged == Spot.NOWHERE || Math.abs(x - dragStart) < DRAG_START && !moving) {
			return;
		}

		moving = true;

		if (dragged.kind() == Kind.MUSIC) {
			editor.workspace().drag(old -> old.withMusic(old.music(), Math.max(0, valueBefore - (x - dragStart) / scale.pixelsPerSecond())));
			return;
		}

		if (dragged.shot() >= project.shots().size()) {
			dragged = Spot.NOWHERE;
			return;
		}

		double start = project.startOf(dragged.shot());
		double moved = (x - dragStart) / scale.pixelsPerSecond();

		switch (dragged.kind()) {
			case END -> {
				double end = snap(scale.second(x));
				editor.dragShot(dragged.shot(), shot -> shot.lasting(end - start));
			}
			case START -> {
				double cut = Math.min(shotBefore.seconds() - Shot.MIN_SECONDS, moved);
				editor.dragShot(dragged.shot(), shot -> cut < Shot.MIN_SECONDS ? shotBefore : editor.withoutStart(shotBefore, cut));
			}
			case KEY -> {
				double at = snap(scale.second(x)) - start;
				editor.dragShot(dragged.shot(), shot -> dragged.index() < shot.keys().size() ? shot.withKeyAt(dragged.index(), at) : shot);
			}
			case BURST -> {
				double at = Math.clamp(snap(scale.second(x)) - start, 0, shotBefore.seconds());
				editor.dragShot(dragged.shot(), shot -> withBurstAt(shotBefore, dragged.index(), at));
			}
			case TEXT, TEXT_START, TEXT_END -> moveText(start, moved, scale.second(x));
			default -> {
			}
		}
	}

	private void moveText(double shotStart, double moved, double second) {
		double length = shotBefore.seconds();
		Text text = shotBefore.effects().text();
		double from = text.startIn(length);
		double to = text.endIn(length);

		if (dragged.kind() == Kind.TEXT) {
			double shift = Math.clamp(moved, -from, Math.max(-from, length - to));
			from += shift;
			to += shift;
		} else if (dragged.kind() == Kind.TEXT_START) {
			from = Math.clamp(snap(second) - shotStart, 0, Math.max(0, to - Text.MIN_SECONDS));
		} else {
			to = Math.clamp(snap(second) - shotStart, Math.min(length, from + Text.MIN_SECONDS), length);
		}

		Text changed = text.withTimes(from, to > length - 0.01 ? null : to);
		editor.dragShot(dragged.shot(), shot -> shot.withEffects(shot.effects().withText(changed)));
	}

	private static Shot withBurstAt(Shot shot, int index, double at) {
		List<Burst> bursts = new ArrayList<>(shot.effects().bursts());
		Burst old = bursts.get(index);
		bursts.set(index, new Burst(at, old.kind(), old.position(), old.color()));
		return shot.withEffects(shot.effects().withBursts(bursts));
	}

	/** @return the shot in front of which the moved ones are put */
	private int placeAt(Project project, double x) {
		double second = scale.second(x);
		return (int) IntStream.range(0, project.shots().size()).filter(i -> (project.startOf(i) + project.startOf(i + 1)) / 2 < second).count();
	}

	@Override
	public void onRelease(MouseButtonEvent event) {
		Project project = editor.project();

		if (moving && dragged.kind() == Kind.SHOT) {
			editor.moveSelection(placeAt(project, event.x()));
		} else if (!moving && dragged.kind() == Kind.SHOT && editor.selection().size() > 1 && dragged.shot() < project.shots().size()) {
			editor.select(dragged.shot());
		}

		editor.workspace().finishDrag();

		if (moving && dragged.kind() == Kind.KEY && dragged.shot() < project.shots().size()) {
			editor.selectKey(dragged.shot(), Math.min(dragged.index(), project.shots().get(dragged.shot()).keys().size() - 1));
		}

		scrubbing = false;
		moving = false;
		dragged = Spot.NOWHERE;
		snapped = -1;
	}

	private void scrollAtTheEdges() {
		boolean scrolls = scrubbing || moving && dragged.kind() != Kind.MUSIC && dragged.kind() != Kind.START;
		double right = getRight() - SCROLL_ZONE;
		double left = getX() + HEAD + SCROLL_ZONE;

		if (scrolls && (mouseX > right || mouseX < left && scale.start() > 0)) {
			scale.scroll(mouseX > right ? SCROLL_SPEED : -SCROLL_SPEED);
			moveTo(mouseX);
		}
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (Minecraft.getInstance().hasShiftDown() || scrollX != 0) {
			scale.scroll(-(scrollX + scrollY) * 80);
		} else {
			scale.zoom(scrollY, mouseX);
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

	/** Things jump to the beat of the music, to cuts, markers and the playhead when they come close. */
	private double snap(double second) {
		Project project = editor.project();
		DoubleStream places = DoubleStream.concat(DoubleStream.of(editor.playhead()), project.markers().stream().mapToDouble(Double::doubleValue));
		int own = dragged.shot();
		places = DoubleStream.concat(places, IntStream.rangeClosed(0, project.shots().size()).filter(i -> i <= own || dragged.kind() != Kind.END && i == own + 1)
				.mapToDouble(project::startOf));
		Optional<Music> music = editor.music().filter(heard -> heard.beat().isPresent());

		if (music.isPresent()) {
			double beat = music.get().beat().getAsDouble();
			double offset = music.get().firstBeat() - project.musicStart();
			places = DoubleStream.concat(places, DoubleStream.of(Math.round((second - offset) / beat) * beat + offset));
		}

		return snap(second, places);
	}

	private double snapToCuts(double second) {
		Project project = editor.project();
		return snap(second, DoubleStream.concat(project.markers().stream().mapToDouble(Double::doubleValue),
				IntStream.rangeClosed(0, project.shots().size()).mapToDouble(project::startOf)));
	}

	private double snap(double second, DoubleStream places) {
		snapped = -1;

		if (editor.isSnapping()) {
			places.boxed().min((a, b) -> Double.compare(Math.abs(a - second), Math.abs(b - second)))
					.filter(nearest -> Math.abs(nearest - second) * scale.pixelsPerSecond() <= SNAP).ifPresent(nearest -> snapped = nearest);
		}

		return snapped < 0 ? second : snapped;
	}

	private int x(double second) {
		return scale.x(second);
	}

	private int left() {
		return getX() + HEAD + MARGIN;
	}

	private int keyX(Project project, int shot, int key) {
		Key keyframe = project.shots().get(shot).keys().get(key);
		int left = x(project.startOf(shot)) + KEY + 5;
		int right = x(project.startOf(shot + 1)) - KEY - 7;
		return Math.clamp(x(project.startOf(shot) + keyframe.at()), left, Math.max(left, right));
	}

	private int textTop() {
		return getY() + RULER + 2;
	}

	private int shotsTop() {
		return textTop() + LANE + GAP;
	}

	private int shotsHeight() {
		return effectsTop() - GAP - shotsTop();
	}

	private int keysY() {
		return shotsTop() + shotsHeight() - 13;
	}

	private int effectsTop() {
		return musicTop() - GAP - LANE;
	}

	private int musicTop() {
		return getBottom() - MUSIC - 6;
	}
}
