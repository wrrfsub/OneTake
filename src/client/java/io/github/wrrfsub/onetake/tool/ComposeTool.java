package io.github.wrrfsub.onetake.tool;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import io.github.wrrfsub.onetake.mcp.ToolException;
import io.github.wrrfsub.onetake.mcp.ToolResult;
import io.github.wrrfsub.onetake.project.Workspace;
import io.github.wrrfsub.onetake.sound.Song;
import io.github.wrrfsub.onetake.video.Library;

/** Writes music that fits a video. */
final class ComposeTool extends RecordTool<ComposeTool.Input> {
	private static final int MAX_PARTS = 16;
	private static final int MAX_BARS = 32;
	private static final double LONGEST = 300;

	record Input(String name, String mood, Double beatsPerMinute, List<Section> parts, Double variant) {
	}

	record Section(String part, Double bars) {
	}

	private final Library library;
	private final Workspace workspace;
	private final Jobs jobs;

	ComposeTool(Library library, Workspace workspace, Jobs jobs) {
		super("compose", Input.class);
		this.library = library;
		this.workspace = workspace;
		this.jobs = jobs;
	}

	@Override
	ToolResult call(Input input) throws Exception {
		String name = Arguments.fileName("name", input.name());
		Song song = song(input);

		return jobs.run(() -> "writing music", () -> {
			String file = library.compose(name, song);
			Game.change(workspace, project -> project.withMusic(file, 0));
			return ToolResult.text(describe(file, song));
		});
	}

	private static Song song(Input input) {
		Song.Mood mood = Arguments.choice("mood", input.mood(), Song.Mood.class, Song.Mood.EPIC);
		List<Song.Part> parts = new ArrayList<>();

		for (Section section : Arguments.list("parts", input.parts(), MAX_PARTS)) {
			String name = "Part " + (parts.size() + 1);

			if (section.part() == null) {
				throw new ToolException(name + " needs part.");
			}

			parts.add(new Song.Part(Arguments.choice(name + " part", section.part(), Song.Kind.class, null),
					(int) Arguments.number(name + " bars", section.bars(), 1, MAX_BARS)));
		}

		Song song = new Song(mood, Arguments.number("beats_per_minute", input.beatsPerMinute(), 60, 180, mood.usualSpeed()), parts,
				(long) Arguments.number("variant", input.variant(), 0, 1000, 0));

		if (song.seconds() > LONGEST) {
			throw new ToolException(String.format(Locale.ROOT, "That would be %.0f s long. Use fewer bars, for up to %.0f s.", song.seconds(), LONGEST));
		}

		return song;
	}

	private static String describe(String file, Song song) {
		StringBuilder text = new StringBuilder(String.format(Locale.ROOT,
				"%s is %.2f s long and is now the music of the timeline, from its start. A beat is %.4f s, a bar %.4f s.", file, song.seconds(), song.beat(), song.bar()));
		int bar = 0;

		for (Song.Part part : song.parts()) {
			text.append(String.format(Locale.ROOT, "\n%s: %.3f to %.3f s", part.kind().name().toLowerCase(Locale.ROOT), bar * song.bar(), (bar + part.bars()) * song.bar()));
			bar += part.bars();
		}

		return text.append("\nGive shots lengths of whole bars or beats, so that every cut is on the beat, and start your best shot with the drop.").toString();
	}
}
