package io.github.wrrfsub.onetake.tool;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

import io.github.wrrfsub.onetake.acting.Performance;
import io.github.wrrfsub.onetake.acting.Track;
import io.github.wrrfsub.onetake.camera.Easing;
import io.github.wrrfsub.onetake.camera.Keyframe;
import io.github.wrrfsub.onetake.mcp.ToolException;
import io.github.wrrfsub.onetake.mcp.ToolResult;
import io.github.wrrfsub.onetake.project.Burst;
import io.github.wrrfsub.onetake.project.Effects;
import io.github.wrrfsub.onetake.project.Follow;
import io.github.wrrfsub.onetake.project.Key;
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
import io.github.wrrfsub.onetake.project.Workspace;
import io.github.wrrfsub.onetake.replay.ReplayWorld;
import io.github.wrrfsub.onetake.video.ContactSheet;
import io.github.wrrfsub.onetake.video.Library;
import io.github.wrrfsub.onetake.video.Take;

final class FilmTool extends RecordTool<FilmTool.Input> {
	record Input(String name, Integer place, List<View> keyframes, Double seconds, String easing, Double time, Double timeEnd,
			String weather, Boolean showPlayer, String look, String picture, String title, String subtitle, String textStyle, String textPlace, String textColor, Double textStart, Double textEnd,
			Double worldSpeed, Double worldSpeedEnd, Double shake, String transition, String sound, List<Happening> effects, List<Member> cast,
			Double replayStart, Followed follow, Boolean draft, Boolean force) {
	}

	/** Something that happens in the shot, like a firework. */
	record Happening(String kind, Double at, List<Double> position, String color) {
	}

	record Member(String act, Double start) {
	}

	private final Library library;
	private final Workspace workspace;
	private final Production production;
	private final Jobs jobs;

	FilmTool(Library library, Workspace workspace, Production production, Jobs jobs) {
		super("film", Input.class);
		this.library = library;
		this.workspace = workspace;
		this.production = production;
		this.jobs = jobs;
	}

	@Override
	ToolResult call(Input input) throws Exception {
		Shot shot = shot(input);
		VideoSize size = workspace.project().size();
		int place = input.place() == null ? -1 : (int) Arguments.number("place", input.place().doubleValue(), 1, Project.MAX_SHOTS) - 1;

		if (workspace.project().shot(shot.name()).isEmpty() && workspace.project().shots().size() >= Project.MAX_SHOTS) {
			throw new ToolException("The timeline is full. It can't have more than " + Project.MAX_SHOTS + " shots.");
		}

		if (shot.picture() != null) {
			production.media(shot.picture());
		}

		boolean draft = Arguments.flag(input.draft(), false);

		if (!Arguments.flag(input.force(), false)) {
			refuseProblems(shot, size.fps());
		}

		return jobs.run(production::progress, () -> {
			Game.change(workspace, project -> place < 0 ? project.with(shot) : project.withShotAt(place, shot));
			return describe(draft ? production.draft(shot, size) : production.film(shot, size), draft);
		});
	}

	private Shot shot(Input input) throws Exception {
		String name = Arguments.fileName("name", input.name());
		double seconds = Arguments.number("seconds", input.seconds(), Shot.MIN_SECONDS, Shot.MAX_SECONDS);
		Easing easing = Arguments.choice("easing", input.easing(), Easing.class, Easing.NONE);
		List<View> views = Arguments.list("keyframes", input.keyframes(), Shot.MAX_KEYS);
		Double time = Arguments.timeOfDay("time", input.time());
		Double timeEnd = Arguments.timeOfDay("time_end", input.timeEnd());

		if (timeEnd != null && time == null) {
			throw new ToolException("time_end needs time as well.");
		}

		return new Shot(name, seconds, keys(input, views, seconds, easing), easing, time, timeEnd,
				Arguments.choice("weather", input.weather(), Weather.class, Weather.CLEAR), Arguments.flag(input.showPlayer(), false), input.picture(), effects(input));
	}

	/** Where the shot starts in the replay, or null outside of replays. */
	private static Double moment(Input input) throws Exception {
		Optional<Double> end = Game.call(() -> ReplayWorld.current().map(replay -> replay.info().seconds()));

		if (end.isEmpty()) {
			return null;
		}

		return Arguments.number("replay_start", input.replayStart(), 0, end.get());
	}

	private Effects effects(Input input) throws Exception {
		List<Role> roles = new ArrayList<>();

		if (input.cast() != null && !input.cast().isEmpty()) {
			for (Member member : Arguments.list("cast", input.cast(), Effects.MAX_ROLES)) {
				if (library.performance(member.act()).isEmpty()) {
					throw new ToolException("There is no act called " + member.act() + ". Make it with the act tool, or let the player record one in the editor.");
				}

				roles.add(new Role(member.act(), Arguments.number("start", member.start(), 0, Performance.MAX_TICKS / Performance.TICKS_PER_SECOND, 0)));
			}
		}

		return new Effects(
				pace(input),
				Arguments.number("shake", input.shake(), 0, 1, 0),
				Arguments.choice("look", input.look(), Look.class, Look.NONE),
				Arguments.choice("transition", input.transition(), Transition.class, Transition.CUT),
				Arguments.choice("sound", input.sound(), Sound.class, Sound.NONE),
				new Text(Arguments.text("title", input.title()), Arguments.text("subtitle", input.subtitle()),
						Arguments.choice("text_style", input.textStyle(), Text.Style.class, Text.Style.CLEAN),
						Arguments.choice("text_place", input.textPlace(), Text.Place.class, Text.Place.AUTO), Arguments.color("text_color", input.textColor()),
						textTime("text_start", input.textStart(), 0, input.seconds()),
						textTime("text_end", input.textEnd(), (input.textStart() == null ? 0 : input.textStart()) + Text.MIN_SECONDS, input.seconds())),
				roles, bursts(input), moment(input), input.follow() == null ? null : input.follow().follow());
	}

	private static Double textTime(String name, Double value, double earliest, double latest) {
		return value == null ? null : Double.valueOf(Arguments.number(name, value, earliest, latest));
	}

	private static Pace pace(Input input) {
		double start = Arguments.number("world_speed", input.worldSpeed(), 0, Pace.MAX, 1);
		return new Pace(start, Arguments.number("world_speed_end", input.worldSpeedEnd(), 0, Pace.MAX, start));
	}

	private static List<Burst> bursts(Input input) {
		List<Burst> bursts = new ArrayList<>();

		if (input.effects() == null || input.effects().isEmpty()) {
			return bursts;
		}

		for (Happening happening : Arguments.list("effects", input.effects(), Effects.MAX_BURSTS)) {
			String name = "Effect " + (bursts.size() + 1);

			if (happening.kind() == null) {
				throw new ToolException(name + " needs kind.");
			}

			bursts.add(new Burst(Arguments.number(name + " at", happening.at(), 0, input.seconds(), 0),
					Arguments.choice(name + " kind", happening.kind(), Burst.Kind.class, null),
					Arguments.position(name + " position", happening.position()), Arguments.color(name + " color", happening.color())));
		}

		return bursts;
	}

	private List<Key> keys(Input input, List<View> views, double seconds, Easing easing) throws Exception {
		if (input.follow() != null) {
			return followingKeys(input, views, seconds);
		}

		List<Keyframe> keyframes = new ArrayList<>();

		for (View view : views) {
			keyframes.add(view.toKeyframe("Keyframe " + (keyframes.size() + 1)));
		}

		if (views.stream().map(View::at).allMatch(Objects::isNull)) {
			return Shot.steady(keyframes, seconds, easing);
		}

		List<Key> keys = new ArrayList<>();
		double earliest = 0;

		for (int i = 0; i < views.size(); i++) {
			double at = Arguments.number("Keyframe " + (i + 1) + " at", views.get(i).at(), earliest, seconds);
			keys.add(new Key(at, keyframes.get(i)));
			earliest = at + Shot.MIN_KEY_DISTANCE;
		}

		return keys;
	}

	/** The views are told from where somebody stands, who is somewhere else at each of them. */
	private List<Key> followingKeys(Input input, List<View> views, double seconds) throws Exception {
		Follow follow = input.follow().follow();
		Double moment = moment(input);
		double start = moment == null ? startOf(input, follow.who()) : moment;
		Track track = moment == null ? new Track(library.performance(follow.who()).getFirst()) : Followed.inReplay(follow.who());
		Pace pace = pace(input);
		List<Key> keys = new ArrayList<>();
		double earliest = 0;

		for (int i = 0; i < views.size(); i++) {
			String name = "Keyframe " + (i + 1);
			double steady = views.size() == 1 ? 0 : seconds * i / (views.size() - 1);
			double at = Arguments.number(name + " at", views.get(i).at(), earliest, seconds, Math.max(earliest, steady));
			keys.add(new Key(at, input.follow().place(views.get(i), name, track, start + pace.worldSecond(at, seconds))));
			earliest = at + Shot.MIN_KEY_DISTANCE;
		}

		return keys;
	}

	private static double startOf(Input input, String act) {
		return (input.cast() == null ? List.<Member>of() : input.cast()).stream().filter(member -> act.equals(member.act())).findFirst()
				.map(member -> member.start() == null ? 0 : member.start())
				.orElseThrow(() -> new ToolException("follow needs somebody who is in the cast of the shot."));
	}

	private void refuseProblems(Shot shot, int fps) throws Exception {
		List<String> problems = Game.callWithCamera(() -> production.pathProblems(shot, fps));

		if (!problems.isEmpty()) {
			throw new ToolException("Nothing was filmed, because of this:\n- " + String.join("\n- ", problems)
					+ "\nChange the keyframes, or use force if it's meant to be like this.");
		}
	}

	private static ToolResult describe(Production.Filmed filmed, boolean draft) {
		Take take = filmed.take();
		String text = String.format(Locale.ROOT, draft ? "Tried %s: %.1f s. It's on the timeline, and make_video films it in full quality. "
				: "Filmed %s: %.1f s, %dx%d at %d fps. It's on the timeline. ",
				take.shot().name(), take.shot().seconds(), take.size().width(), take.size().height(), take.size().fps())
				+ (filmed.problems().isEmpty() ? "No jumps or dark parts found." : "Problems:\n- " + String.join("\n- ", filmed.problems()))
				+ "\nThe pictures go from the start to the end, " + ContactSheet.columns(filmed.pictures().size()) + " in a row.";
		return ToolResult.text(text).withJpeg(ContactSheet.jpeg(filmed.pictures()));
	}
}
