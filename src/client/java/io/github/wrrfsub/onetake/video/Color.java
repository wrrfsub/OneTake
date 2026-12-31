package io.github.wrrfsub.onetake.video;

import java.util.List;

final class Color {
	/** Without these, players guess how to turn the video back into colours and some guess wrong. */
	static final List<String> TAGS = List.of(
			"-color_primaries", "bt709", "-color_trc", "bt709", "-colorspace", "bt709", "-color_range", "tv");

	private Color() {
	}
}
