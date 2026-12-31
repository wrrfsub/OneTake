package io.github.wrrfsub.onetake.tool;

import java.util.Locale;
import java.util.stream.Collectors;

import io.github.wrrfsub.onetake.mcp.ToolResult;
import io.github.wrrfsub.onetake.video.Ffmpeg;
import io.github.wrrfsub.onetake.video.Library;
import io.github.wrrfsub.onetake.video.Music;

final class ListenTool extends RecordTool<ListenTool.Input> {
	record Input(String music) {
	}

	private final Library library;

	ListenTool(Library library) {
		super("listen", Input.class);
		this.library = library;
	}

	@Override
	ToolResult call(Input input) throws Exception {
		Music music = Music.listen(Ffmpeg.find(library.programs()), Arguments.media(library, input.music()));
		String beat = music.beat().isEmpty() ? "No steady beat found, cut where the loudness changes."
				: String.format(Locale.ROOT, "Beats every %.4f s (%.1f per minute), the first at %.2f s. Bars are most likely 4 beats, %.3f s.",
						music.beat().getAsDouble(), 60 / music.beat().getAsDouble(), music.firstBeat(), 4 * music.beat().getAsDouble());

		return ToolResult.text(String.format(Locale.ROOT, "%s is %.1f s long.\n%s\nLoudness from 0 to 9, one number for every %d seconds: %s",
				input.music(), music.seconds(), beat, Music.LOUDNESS_STEP,
				music.loudness().stream().map(String::valueOf).collect(Collectors.joining(" "))));
	}
}
