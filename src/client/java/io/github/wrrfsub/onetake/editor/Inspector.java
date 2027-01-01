package io.github.wrrfsub.onetake.editor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;
import java.util.function.UnaryOperator;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

import io.github.wrrfsub.onetake.camera.Easing;
import io.github.wrrfsub.onetake.camera.Keyframe;
import io.github.wrrfsub.onetake.project.Burst;
import io.github.wrrfsub.onetake.project.Effects;
import io.github.wrrfsub.onetake.project.Follow;
import io.github.wrrfsub.onetake.project.Look;
import io.github.wrrfsub.onetake.project.Pace;
import io.github.wrrfsub.onetake.project.Project;
import io.github.wrrfsub.onetake.project.Role;
import io.github.wrrfsub.onetake.project.Shot;
import io.github.wrrfsub.onetake.project.Sound;
import io.github.wrrfsub.onetake.project.Text;
import io.github.wrrfsub.onetake.project.Transition;
import io.github.wrrfsub.onetake.project.VideoSize;
import io.github.wrrfsub.onetake.project.Weather;
import io.github.wrrfsub.onetake.replay.ReplayWorld;

/** The settings of what is selected: a keyframe, a shot, or else the whole video. */
final class Inspector {
	private static final double TICKS_PER_HOUR = 1000;
	private static final double DAY = 24_000;
	private static final double SUNSET = 11_500;
	private static final double DAWN = 23_500;
	private static final double LONGEST_FADE = 10;
	private static final double NARROWEST = 10;
	private static final double WIDEST = 110;
	private static final int PROBLEM_LINE = 15;
	private static final int MAX_TEXT = 80;
	private static final int MAX_NAME = 30;
	private static final int HEADING = 24;
	private static final int SCROLL_STEP = 40;
	private static final List<int[]> SIZES = List.of(
			new int[] {1920, 1080}, new int[] {2560, 1440}, new int[] {3840, 2160},
			new int[] {1920, 804},
			new int[] {1080, 1920}, new int[] {1080, 1080});
	private static final List<Integer> RATES = List.of(60, 30, 24);
	private static final Map<String, Integer> COLORS = colors();

	/** @param widget or null for a heading */
	private record Row(BooleanSupplier visible, Supplier<Component> heading, AbstractWidget widget) {
	}

	private final Editor editor;
	private final Overlay overlay;
	private final List<Row> rows = new ArrayList<>();
	private final Set<Row> collapsed = new HashSet<>();
	private final Map<Row, Area> headings = new HashMap<>();
	private int scrolled;
	private int overflow;
	private final TextField title;
	private boolean scrollToTitle;

	/** @param openMedia shows the folder for logos to the player */
	Inspector(Editor editor, Overlay overlay, Runnable openMedia) {
		this.editor = editor;
		this.overlay = overlay;
		BooleanSupplier video = () -> editor.selectedShot() < 0;
		BooleanSupplier shot = () -> editor.selectedShot() >= 0;
		BooleanSupplier key = () -> editor.selectedKey() >= 0;

		heading(key, () -> Component.translatable("onetake.editor.keyframe_number", editor.selectedKey() + 1));
		add(key, new NumberField(text("at"), () -> shot().keys().get(editor.selectedKey()).at(),
				at -> editor.dragShot(editor.selectedShot(), old -> old.withKeyAt(editor.selectedKey(), at)), editor.workspace()::finishDrag, 0.02, seconds()));
		add(key, new NumberField(text("zoom"), () -> view().fov(), fov -> editor.dragShot(editor.selectedShot(), old -> {
			Keyframe view = old.keys().get(editor.selectedKey()).view();
			return old.withView(editor.selectedKey(), view.withFov((float) Math.clamp(fov, NARROWEST, WIDEST)));
		}), editor.workspace()::finishDrag, 0.5, Inspector::degrees).between(NARROWEST, WIDEST));

		add(key, new NumberField(text("tilt"), () -> view().roll(), roll -> editor.dragShot(editor.selectedShot(), old ->
				old.withView(editor.selectedKey(), old.keys().get(editor.selectedKey()).view().withRoll((float) Math.clamp(roll, -180, 180)))),
				editor.workspace()::finishDrag, 0.5, Inspector::degrees));

		heading(shot, () -> editor.selection().size() > 1
				? Component.literal(editor.selection().size() + " " + text("shots").getString()) : Component.literal(shot().name()));
		number(shot, "length", 0.02, () -> shot().seconds(), (old, seconds) -> old.lasting(seconds), seconds());
		add(shot, choice("movement", Easing.values(), () -> shot().easing(), Shot::withEasing));
		add(shot, choice("time_mode", () -> text("time_mode." + timeMode()).getString(), menu -> {
			chooseTime(menu, "world", old -> old.withTime(null, null));
			chooseTime(menu, "fixed", old -> old.withTime(old.time() == null ? SUNSET : old.time(), null));
			chooseTime(menu, "moves", old -> old.withTime(old.time() == null ? SUNSET : old.time(), DAWN));
		}));
		clock(() -> shot.getAsBoolean() && shot().time() != null, "time", () -> shot().time(), (old, time) -> old.withTime(time, old.timeEnd()));
		clock(() -> shot.getAsBoolean() && shot().timeEnd() != null, "time_end", () -> shot().timeEnd(), (old, time) -> old.withTime(old.time(), time));
		add(shot, choice("weather", Weather.values(), () -> shot().weather(), Shot::withWeather));
		add(() -> shot.getAsBoolean() && ReplayWorld.current().isEmpty(), new Switch(text("player"), () -> shot().showPlayer(), () -> change(old -> old.withShowPlayer(!old.showPlayer()))));

		BooleanSupplier inReplay = () -> shot.getAsBoolean() && effects().moment() != null && ReplayWorld.current().isPresent();
		heading(inReplay, () -> text("replay"));
		effect(inReplay, "moment", 0.05, () -> effects().moment(), (old, moment) -> old.withMoment(Math.max(0, moment)), seconds());
		add(inReplay, choice("follow", () -> effects().follow() == null ? text("follow.nobody").getString() : effects().follow().who(), menu -> {
			menu.choice(text("follow.nobody"), "", effects().follow() == null, () -> change(old -> old.withEffects(old.effects().withFollow(null))));

			for (String name : Editor.people()) {
				boolean chosen = effects().follow() != null && effects().follow().who().equals(name);
				menu.choice(Component.literal(name), "", chosen, () -> change(old -> old.withEffects(old.effects().withFollow(new Follow(name, true)))));
			}
		}));
		add(() -> inReplay.getAsBoolean() && effects().follow() != null, new Switch(text("follow.turns"), () -> effects().follow().turns(),
				() -> change(old -> old.withEffects(old.effects().withFollow(new Follow(old.effects().follow().who(), !old.effects().follow().turns()))))));

		heading(shot, () -> text("effects"));
		add(shot, choice("look", Look.values(), () -> effects().look(), (old, look) -> old.withEffects(old.effects().withLook(look))));
		add(shot, choice("transition", Transition.values(), () -> effects().transition(), (old, transition) -> old.withEffects(old.effects().withTransition(transition))));
		add(shot, choice("sound", Sound.values(), () -> effects().sound(), (old, sound) -> old.withEffects(old.effects().withSound(sound))));
		effect(shot, "world_speed", 0.02, () -> effects().pace().start(), (old, speed) -> old.withPace(old.pace().isSteady()
				? new Pace(limited(speed), limited(speed)) : new Pace(limited(speed), old.pace().end())), Inspector::speed);
		effect(shot, "world_speed_end", 0.02, () -> effects().pace().end(), (old, speed) -> old.withPace(new Pace(old.pace().start(), limited(speed))),
				Inspector::speed);
		add(shot, new NumberField(text("shake"), () -> effects().shake(), shake -> drag(old -> old.withShake(Math.clamp(shake, 0, 1))),
				editor.workspace()::finishDrag, 0.01, shake -> String.format(Locale.ROOT, "%.0f%%", shake * 100)).between(0, 1));
		add(shot, choice("bursts", () -> effects().bursts().isEmpty() ? text("bursts.none").getString() : String.valueOf(effects().bursts().size()), menu -> {
			menu.heading(text("bursts.add"));

			for (Burst.Kind kind : Burst.Kind.values()) {
				menu.choice(text("bursts." + kind.name().toLowerCase(Locale.ROOT)), "", false, () -> editor.addBurst(kind));
			}

			if (!effects().bursts().isEmpty()) {
				menu.divider().action(Icon.TRASH, text("bursts.remove"), "", () -> change(old -> old.withEffects(old.effects().withBursts(List.of()))));
			}
		}));

		heading(shot, () -> text("text"));
		title = new TextField(text("title_text"), () -> effects().text().title(), title -> write(old -> old.withTitle(title)),
				editor.workspace()::finishDrag, MAX_TEXT);
		add(shot, title);
		add(shot, new TextField(text("subtitle_text"), () -> effects().text().subtitle(), subtitle -> write(old -> old.withSubtitle(subtitle)),
				editor.workspace()::finishDrag, MAX_TEXT));
		BooleanSupplier written = () -> shot.getAsBoolean() && !effects().text().isEmpty();
		add(written, choice("text_place", Text.Place.values(), () -> effects().text().place(), (old, place) -> old.withEffects(old.effects().withText(old.effects().text().withPlace(place)))));
		add(written, choice("text_style", Text.Style.values(), () -> effects().text().style(), (old, style) -> old.withEffects(old.effects().withText(old.effects().text().withStyle(style)))));
		add(written, choice("text_color", () -> text("color." + colorName()).getString(), menu -> COLORS.forEach((name, color) ->
				menu.choice(text("color." + name), "", name.equals(colorName()), () -> change(old -> old.withEffects(old.effects().withText(old.effects().text().withColor(color))))))));
		effect(written, "text_start", 0.02, () -> effects().text().startIn(shot().seconds()),
				(old, start) -> old.withText(old.text().withTimes(Math.max(0, start), old.text().end())), seconds());
		effect(written, "text_end", 0.02, () -> effects().text().endIn(shot().seconds()),
				(old, end) -> old.withText(old.text().withTimes(old.text().start(), Math.max(Text.MIN_SECONDS, end))), seconds());
		add(shot, choice("logo", () -> shot().picture() == null ? text("no_logo").getString() : shot().picture(), menu -> {
			menu.choice(text("no_logo"), "", shot().picture() == null, () -> change(old -> old.withPicture(null)));

			for (String picture : editor.pictures()) {
				menu.choice(Component.literal(picture), "", picture.equals(shot().picture()), () -> change(old -> old.withPicture(picture)));
			}

			menu.divider().action(Icon.FOLDER, text("add_logo"), "", openMedia);
		}));
		effect(() -> shot.getAsBoolean() && !effects().roles().isEmpty(), "players_start", 0.02, () -> effects().roles().getFirst().start(),
				Inspector::startingAt, seconds());

		heading(video, () -> text("video"));
		add(video, new TextField(text("project_name"), () -> editor.project().name(), name -> editor.workspace().drag(project -> project.withName(name)),
				editor.workspace()::finishDrag, MAX_NAME));
		add(video, choice("size", () -> size().width() + " x " + size().height(), menu -> {
			for (int[] size : SIZES) {
				boolean chosen = size[0] == size().width() && size[1] == size().height();
				menu.choice(text("size." + size[0] + "x" + size[1]), size[0] + " x " + size[1], chosen, () -> resize(size[0], size[1], size().fps()));
			}
		}));
		add(video, choice("rate", () -> size().fps() + " fps", menu -> {
			for (int rate : RATES) {
				menu.choice(text("rate." + rate), rate + " fps", size().fps() == rate, () -> resize(size().width(), size().height(), rate));
			}
		}));
		add(video, new Switch(text("motion_blur"), () -> size().motionBlur(), () -> editor.workspace().change(project ->
				project.withSize(new VideoSize(size().width(), size().height(), size().fps(), !size().motionBlur())))));
		projectNumber(video, "fade_in", project -> project.fadeIn(),
				(project, value) -> project.withFades(Math.clamp(value, 0, LONGEST_FADE), project.fadeOut()));
		projectNumber(video, "fade_out", project -> project.fadeOut(),
				(project, value) -> project.withFades(project.fadeIn(), Math.clamp(value, 0, LONGEST_FADE)));
		projectNumber(() -> video.getAsBoolean() && editor.project().music() != null, "music_start", project -> project.musicStart(),
				(project, value) -> project.withMusic(project.music(), Math.max(0, value)));
		add(() -> video.getAsBoolean() && editor.project().music() != null, new NumberField(text("music_volume"), () -> editor.project().musicVolume(),
				volume -> editor.workspace().drag(project -> project.withMusicVolume(Math.clamp(volume, 0, Project.LOUDEST))),
				editor.workspace()::finishDrag, 0.01, volume -> String.format(Locale.ROOT, "%.0f%%", volume * 100)).between(0, Project.LOUDEST));

		heading(editor::isFlying, () -> text("camera"));
		add(editor::isFlying, new NumberField(text("zoom"), () -> editor.camera().pose().fov(),
				fov -> editor.camera().zoom((float) Math.clamp(fov, NARROWEST, WIDEST)), () -> { }, 0.5, Inspector::degrees)
				.between(NARROWEST, WIDEST));
		add(editor::isFlying, new NumberField(text("tilt"), () -> editor.camera().pose().roll(), editor.camera()::setRoll, () -> { }, 0.5,
				Inspector::degrees));
		add(editor::isFlying, new NumberField(text("speed"), () -> editor.camera().speed(), speed -> editor.camera().setSpeed(speed),
				() -> { }, 0.05, speed -> String.format(Locale.ROOT, "%.1fx", speed)).between(0, FreeCamera.FASTEST));
	}

	private static Map<String, Integer> colors() {
		Map<String, Integer> colors = new LinkedHashMap<>();
		colors.put("white", null);
		colors.put("yellow", 0xFFE14D);
		colors.put("orange", 0xFF9B3D);
		colors.put("red", 0xFF5A4F);
		colors.put("blue", 0x5CE1FF);
		colors.put("green", 0x7CFF8A);
		colors.put("purple", 0xC79BFF);
		return colors;
	}

	List<AbstractWidget> widgets() {
		return rows.stream().map(Row::widget).filter(widget -> widget != null).toList();
	}

	void hide() {
		widgets().forEach(widget -> widget.visible = false);
	}

	/** Opens or closes the group whose heading is under the mouse. */
	boolean click(double x, double y) {
		for (Map.Entry<Row, Area> heading : headings.entrySet()) {
			if (heading.getValue().contains(x, y)) {
				if (!collapsed.remove(heading.getKey())) {
					collapsed.add(heading.getKey());
				}

				return true;
			}
		}

		return false;
	}

	/** Lets the player type the title of the selected shot. */
	AbstractWidget openTitle() {
		rows.stream().takeWhile(row -> row.widget() != title).filter(row -> row.widget() == null).reduce((first, last) -> last).ifPresent(collapsed::remove);
		scrollToTitle = true;
		title.edit();
		return title;
	}

	boolean canScroll() {
		return overflow > 0;
	}

	void scroll(double steps) {
		scrolled = Math.clamp((int) (scrolled - steps * SCROLL_STEP), 0, overflow);
	}

	/** Puts the settings that matter right now below each other. The ones that don't fit are reached by scrolling. */
	void draw(GuiGraphicsExtractor graphics, Area area) {
		scroll(0);
		int top = area.y() - scrolled;
		int y = top;
		boolean open = true;
		headings.clear();

		for (Row row : rows) {
			boolean visible = row.visible().getAsBoolean() && (open || row.widget() == null);

			if (row.widget() != null) {
				row.widget().visible = visible && y >= area.y() && y + Theme.ROW <= area.bottom();
			}

			if (!visible) {
				continue;
			}

			if (row.widget() == null) {
				boolean first = y == top;
				open = !collapsed.contains(row);
				y += first ? 0 : 10;

				if (y >= area.y() && y + HEADING <= area.bottom()) {
					if (!first) {
						graphics.fill(area.x(), y - 8, area.right(), y - 7, Theme.LINE);
					}

					Paint.text(graphics, Type.STRONG, Paint.shorten(Type.STRONG, row.heading().get().getString(), area.width() - 24), area.x(), y + 12, Theme.TEXT);
					Paint.icon(graphics, open ? Icon.DOWN : Icon.COLLAPSED, area.right() - 18, y + 12, Theme.FAINT);
					headings.put(row, new Area(area.x(), y, area.width(), HEADING));
				}

				y += HEADING + (open ? 6 : 0);
			} else {
				row.widget().setRectangle(area.width(), Theme.ROW, area.x(), y);

				if (scrollToTitle && row.widget() == title) {
					scrolled += y + 2 * Theme.ROW > area.bottom() ? y + 4 * Theme.ROW - area.bottom() : Math.min(0, y - area.y());
					scrollToTitle = false;
				}

				y += Theme.ROW + 5;
			}
		}

		int length = y - top;
		overflow = Math.max(0, length - area.height());

		if (canScroll()) {
			int bar = area.height() * area.height() / length;
			int barY = area.y() + (area.height() - bar) * Math.min(scrolled, overflow) / overflow;
			graphics.fill(area.right() + 7, barY, area.right() + 9, barY + bar, Theme.LINE);
		}

		if (editor.selectedShot() >= 0) {
			drawProblems(graphics, new Area(area.x(), y + 10, area.width(), area.bottom() - y - 10));
		}
	}

	private void drawProblems(GuiGraphicsExtractor graphics, Area area) {
		List<String> problems = editor.problemsOf(shot());

		if (problems.isEmpty()) {
			return;
		}

		List<FormattedCharSequence> lines = Type.SMALL.font().split(Component.literal(problems.getFirst()), area.width() - 44);
		int height = lines.size() * PROBLEM_LINE + 16;

		if (height > area.height()) {
			return;
		}

		Paint.rounded(graphics, area.x(), area.y(), area.width(), height, Theme.RADIUS, 0xFF2A2118);
		Paint.icon(graphics, Icon.ALERT, area.x() + 10, area.y() + 8 + PROBLEM_LINE / 2, Theme.BUSY);

		for (int i = 0; i < lines.size(); i++) {
			Paint.text(graphics, Type.SMALL, lines.get(i), area.x() + 34, area.y() + 8 + i * PROBLEM_LINE + PROBLEM_LINE / 2, 0xFFE8D9BE);
		}
	}

	@FunctionalInterface
	private interface Change<T> {
		T apply(T old, double value);
	}

	private void heading(BooleanSupplier visible, Supplier<Component> heading) {
		rows.add(new Row(visible, heading, null));
	}

	private void add(BooleanSupplier visible, AbstractWidget widget) {
		rows.add(new Row(visible, null, widget));
	}

	private void number(BooleanSupplier visible, String name, double step, DoubleSupplier value, Change<Shot> change, DoubleFunction<String> format) {
		add(visible, new NumberField(text(name), value,
				number -> editor.dragShots(old -> change.apply(old, number)), editor.workspace()::finishDrag, step, format));
	}

	private void effect(BooleanSupplier visible, String name, double step, DoubleSupplier value, Change<Effects> change, DoubleFunction<String> format) {
		number(visible, name, step, value, (old, number) -> old.withEffects(change.apply(old.effects(), number)), format);
	}

	private void drag(UnaryOperator<Effects> change) {
		editor.dragShots(old -> old.withEffects(change.apply(old.effects())));
	}

	/** Changes the text of one shot, because several rarely say the same. */
	private void write(UnaryOperator<Text> change) {
		editor.dragShot(editor.selectedShot(), old -> old.withEffects(old.effects().withText(change.apply(old.effects().text()))));
	}

	/** Moves everybody by the same time, so that they stay together. */
	private static Effects startingAt(Effects effects, double start) {
		double shift = Math.max(0, start) - effects.roles().getFirst().start();
		return effects.withRoles(effects.roles().stream().map(role -> new Role(role.performance(), Math.max(0, role.start() + shift))).toList());
	}

	private static double limited(double speed) {
		return Math.clamp(speed, 0, Pace.MAX);
	}

	private static String speed(double speed) {
		return speed == 0 ? text("frozen").getString() : String.format(Locale.ROOT, "%.2fx", speed);
	}

	private String colorName() {
		Integer color = effects().text().color();
		return COLORS.entrySet().stream().filter(entry -> Objects.equals(entry.getValue(), color)).map(Map.Entry::getKey).findFirst().orElse("own");
	}

	private Effects effects() {
		return shot().effects();
	}

	private void projectNumber(BooleanSupplier visible, String name, ToDoubleFunction<Project> value, Change<Project> change) {
		add(visible, new NumberField(text(name), () -> value.applyAsDouble(editor.project()),
				number -> editor.workspace().drag(old -> change.apply(old, number)),
				editor.workspace()::finishDrag, 0.05, seconds()));
	}

	private void clock(BooleanSupplier visible, String name, DoubleSupplier value, Change<Shot> change) {
		add(visible, new NumberField(text(name), value,
				time -> editor.dragShots(old -> change.apply(old, Mth.positiveModulo(time, DAY))),
				editor.workspace()::finishDrag, 50, Inspector::clock).between(0, DAY));
	}

	private ChoiceField choice(String name, Supplier<String> value, Consumer<Menu> fill) {
		return new ChoiceField(overlay, text(name), value, fill);
	}

	/** A setting with a few possible values. Their names are in the language file. */
	private <E extends Enum<E>> ChoiceField choice(String name, E[] values, Supplier<E> value, BiFunction<Shot, E, Shot> change) {
		return choice(name, () -> nameOf(name, value.get()).getString(), menu -> {
			for (E option : values) {
				menu.choice(nameOf(name, option), "", value.get() == option, () -> change(old -> change.apply(old, option)));
			}
		});
	}

	private static Component nameOf(String setting, Enum<?> value) {
		return text(setting + "." + value.name().toLowerCase(Locale.ROOT));
	}

	private void change(UnaryOperator<Shot> change) {
		editor.changeShots(change);
	}

	private void chooseTime(Menu menu, String mode, UnaryOperator<Shot> change) {
		menu.choice(text("time_mode." + mode), "", timeMode().equals(mode), () -> change(change));
	}

	private String timeMode() {
		return shot().time() == null ? "world" : shot().timeEnd() == null ? "fixed" : "moves";
	}

	private void resize(int width, int height, int fps) {
		editor.workspace().change(project -> project.withSize(new VideoSize(width, height, fps, size().motionBlur())));
	}

	private Shot shot() {
		return editor.project().shots().get(editor.selectedShot());
	}

	private Keyframe view() {
		return shot().keys().get(editor.selectedKey()).view();
	}

	private VideoSize size() {
		return editor.project().size();
	}

	private static Component text(String key) {
		return Component.translatable("onetake.editor." + key);
	}

	private static DoubleFunction<String> seconds() {
		return value -> String.format(Locale.ROOT, "%.2f s", value);
	}

	private static String degrees(double fov) {
		return Math.round(fov) + "°";
	}

	private static String clock(double ticks) {
		double hours = (ticks / TICKS_PER_HOUR + 6) % 24;
		return String.format(Locale.ROOT, "%02d:%02d", (int) hours, (int) (hours % 1 * 60));
	}
}
