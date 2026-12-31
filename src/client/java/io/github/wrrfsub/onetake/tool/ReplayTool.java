package io.github.wrrfsub.onetake.tool;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;
import java.util.concurrent.ExecutionException;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LevelLoadingScreen;

import io.github.wrrfsub.onetake.acting.Track;
import io.github.wrrfsub.onetake.mcp.ToolException;
import io.github.wrrfsub.onetake.mcp.ToolResult;
import io.github.wrrfsub.onetake.project.Follow;
import io.github.wrrfsub.onetake.replay.Replay;
import io.github.wrrfsub.onetake.replay.ReplayEvent;
import io.github.wrrfsub.onetake.replay.ReplayInfo;
import io.github.wrrfsub.onetake.replay.ReplayWorld;
import io.github.wrrfsub.onetake.replay.Replays;
import io.github.wrrfsub.onetake.replay.Story;
import io.github.wrrfsub.onetake.studio.Studio;

/** Lets the AI find and open replays, and read what happens in them. */
final class ReplayTool extends RecordTool<ReplayTool.Input> {
	private static final int MOST_LISTED = 20;

	record Input(String open, Double from, Double to, String who) {
	}

	private final Replays replays;
	private final Jobs jobs;

	ReplayTool(Replays replays, Jobs jobs) {
		super("replay", Input.class);
		this.replays = replays;
		this.jobs = jobs;
	}

	@Override
	ToolResult call(Input input) throws Exception {
		if (input.open() != null) {
			return jobs.run(() -> "opening the replay", () -> open(input));
		}

		Replay current = Game.call(() -> ReplayWorld.current().map(ReplayWorld::replay).orElse(null));
		return ToolResult.text(current == null ? "The player isn't in a replay.\n" + list() : describe(current, input));
	}

	private ToolResult open(Input input) throws Exception {
		if (Game.call(() -> Studio.get().isFilming())) {
			throw new ToolException("Something is being filmed. Wait until it's done.");
		}

		try {
			Replay replay = replays.open(input.open()).get().replay();

			while (Game.call(() -> Minecraft.getInstance().gui.screen() instanceof LevelLoadingScreen)) {
				Thread.sleep(50);
			}

			return ToolResult.text(describe(replay, input));
		} catch (ExecutionException e) {
			throw new ToolException(String.valueOf(e.getCause().getMessage()) + "\n" + list());
		}
	}

	private String list() throws IOException {
		List<String> names = replays.names();

		if (names.isEmpty()) {
			return "There are no replays yet. The player records one with the J key while they play, and stops with the same key.";
		}

		StringJoiner lines = new StringJoiner("\n");
		lines.add("Replays, the newest first:");

		for (String name : names.subList(0, Math.min(MOST_LISTED, names.size()))) {
			ReplayInfo info = replays.info(name);
			long marks = info.events().stream().filter(event -> event.type() == ReplayEvent.Type.MARK).count();
			lines.add(String.format(Locale.ROOT, "%s: %.0f s in %s, Minecraft %s%s", name, info.seconds(), info.world(), info.version(),
					marks == 0 ? "" : ", " + marks + " marked moments"));
		}

		return lines.toString();
	}

	private static String describe(Replay replay, Input input) throws Exception {
		ReplayInfo info = replay.info();
		double from = Arguments.number("from", input.from(), 0, info.seconds(), 0);
		double to = Arguments.number("to", input.to(), from, info.seconds(), info.seconds());
		String who = input.who() == null ? Follow.PLAYER : input.who();
		Track track = Followed.inReplay(who);
		Story story = new Story(replay, from, to);
		return String.format(Locale.ROOT, """
				The player is in the replay %s: %.1f s, recorded in %s by %s.
				Other players: %s

				What %s does from %.1f to %.1f s:
				%s

				What happens:
				%s""", replay.name(), info.seconds(), info.world(), info.playerName(),
				replay.others().isEmpty() ? "none" : String.join(", ", replay.others()),
				who.equals(Follow.PLAYER) ? info.playerName() : who, from, to, story.way(who, track), story.events());
	}
}
