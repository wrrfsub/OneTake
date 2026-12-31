package io.github.wrrfsub.onetake.tool;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;

import net.minecraft.world.phys.Vec3;

import io.github.wrrfsub.onetake.mcp.ToolException;
import io.github.wrrfsub.onetake.mcp.ToolResult;
import io.github.wrrfsub.onetake.project.Effects;
import io.github.wrrfsub.onetake.project.Key;
import io.github.wrrfsub.onetake.project.Project;
import io.github.wrrfsub.onetake.project.Role;
import io.github.wrrfsub.onetake.project.Shot;
import io.github.wrrfsub.onetake.project.Transition;
import io.github.wrrfsub.onetake.project.VideoSize;
import io.github.wrrfsub.onetake.project.Workspace;
import io.github.wrrfsub.onetake.video.Library;

final class TimelineTool extends RecordTool<TimelineTool.Input> {
	private static final double LONGEST_FADE = 10;
	private static final double LONGEST_MUSIC = 36_000;

	record Input(List<String> shots, String music, Double musicStart, Double fadeIn, Double fadeOut, Double width, Double height, Double fps,
			Boolean motionBlur) {
	}

	private final Library library;
	private final Workspace workspace;
	private final Production production;

	TimelineTool(Library library, Workspace workspace, Production production) {
		super("timeline", Input.class);
		this.library = library;
		this.workspace = workspace;
		this.production = production;
	}

	@Override
	ToolResult call(Input input) throws Exception {
		if (input.music() != null && !input.music().isEmpty()) {
			Arguments.media(library, input.music());
		}

		change(workspace.project(), input);
		workspace.change(project -> change(project, input));
		return ToolResult.text(describe(workspace.project()));
	}

	private static Project change(Project project, Input input) {
		Project changed = input.shots() == null ? project : project.withShots(arrange(project, input.shots()));
		String music = input.music() == null ? project.music() : input.music().isEmpty() ? null : input.music();
		return changed
				.withMusic(music, Arguments.number("music_start", input.musicStart(), 0, LONGEST_MUSIC, project.musicStart()))
				.withFades(
						Arguments.number("fade_in", input.fadeIn(), 0, LONGEST_FADE, project.fadeIn()),
						Arguments.number("fade_out", input.fadeOut(), 0, LONGEST_FADE, project.fadeOut()))
				.withSize(Arguments.size(input.width(), input.height(), input.fps(), input.motionBlur(), project.size()));
	}

	private static List<Shot> arrange(Project project, List<String> names) {
		List<Shot> shots = new ArrayList<>();

		for (String name : names) {
			Shot shot = project.shot(String.valueOf(name))
					.orElseThrow(() -> new ToolException("There is no shot called " + name + " on the timeline."));

			if (shots.contains(shot)) {
				throw new ToolException(name + " is in the list twice. Film it again under another name to use it twice.");
			}

			shots.add(shot);
		}

		return shots;
	}

	private String describe(Project project) throws IOException {
		VideoSize size = project.size();
		StringJoiner lines = new StringJoiner("\n");
		lines.add(String.format(Locale.ROOT, "The video is %.2f s long, %dx%d at %d fps%s.",
				project.seconds(), size.width(), size.height(), size.fps(), size.motionBlur() ? " with motion blur" : ""));

		for (int i = 0; i < project.shots().size(); i++) {
			lines.add(describe(project, i));
		}

		lines.add(project.music() == null ? "No music." : String.format(Locale.ROOT, "Music: %s from %.2f s.", project.music(), project.musicStart()));
		lines.add(String.format(Locale.ROOT, "Fades: %.1f s in, %.1f s out.", project.fadeIn(), project.fadeOut()));
		return workspace.focus().isEmpty() ? lines.toString() : lines.add(workspace.focus()).toString();
	}

	private String describe(Project project, int index) throws IOException {
		Shot shot = project.shots().get(index);
		double start = project.startOf(index);
		StringBuilder text = new StringBuilder(String.format(Locale.ROOT, "%d. %s, %.2f to %.2f s, easing %s, %s, %s%s%s%s",
				index + 1, shot.name(), start, start + shot.seconds(), shot.easing().name().toLowerCase(Locale.ROOT), time(shot),
				production.isFilmed(shot, project.size()) ? "filmed" : "not filmed like this yet",
				shot.clearWeather() ? "" : ", keeps the weather",
				shot.showPlayer() ? ", shows the player" : "",
				shot.picture() == null ? "" : ", with " + shot.picture()));
		text.append(describe(shot.effects()));

		for (Key key : shot.keys()) {
			text.append(String.format(Locale.ROOT, "\n   at %.2f s: position %s, target %s, fov %.0f%s",
					key.at(), position(key.view().position()), position(key.view().target()), key.view().fov(),
					key.view().roll() == 0 ? "" : String.format(Locale.ROOT, ", tilt %.0f", key.view().roll())));
		}

		return text.toString();
	}

	private static String describe(Effects effects) {
		StringBuilder text = new StringBuilder();

		if (effects.moment() != null) {
			text.append(String.format(Locale.ROOT, ", replay_start %.2f s", effects.moment()));
		}

		if (effects.follow() != null) {
			text.append(", follows ").append(effects.follow().who()).append(effects.follow().turns() ? " and turns with them" : "")
					.append(" (keyframes are told for the world, not for them)");
		}

		if (effects.transition() != Transition.CUT) {
			text.append(", transition ").append(effects.transition().name().toLowerCase(Locale.ROOT));
		}

		if (effects.speed() != 1) {
			text.append(String.format(Locale.ROOT, ", world_speed %.2f", effects.speed()));
		}

		if (effects.shake() != 0) {
			text.append(String.format(Locale.ROOT, ", shake %.2f", effects.shake()));
		}

		if (effects.hasText()) {
			text.append(", title \"").append(effects.title()).append("\", subtitle \"").append(effects.subtitle()).append('"');
		}

		for (Role role : effects.roles()) {
			text.append(String.format(Locale.ROOT, ", act %s from %.2f s", role.performance(), role.start()));
		}

		return text.toString();
	}

	private static String time(Shot shot) {
		if (shot.time() == null) {
			return "time of the world";
		}

		return shot.timeEnd() == null
				? String.format(Locale.ROOT, "time %.0f", shot.time())
				: String.format(Locale.ROOT, "time %.0f to %.0f", shot.time(), shot.timeEnd());
	}

	private static String position(Vec3 position) {
		return String.format(Locale.ROOT, "[%.1f, %.1f, %.1f]", position.x, position.y, position.z);
	}
}
