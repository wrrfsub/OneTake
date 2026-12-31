package io.github.wrrfsub.onetake.tool;

import io.github.wrrfsub.onetake.mcp.ToolException;

record VideoSize(int width, int height, int fps) {
	static final VideoSize FULL_HD = new VideoSize(1920, 1080, 60);

	static VideoSize of(Double width, Double height, Double fps, VideoSize fallback) {
		return new VideoSize(
				even("width", Arguments.number("width", width, 320, 3840, fallback.width())),
				even("height", Arguments.number("height", height, 320, 3840, fallback.height())),
				(int) Arguments.number("fps", fps, 24, 60, fallback.fps()));
	}

	private static int even(String name, double value) {
		if (value % 2 != 0) {
			throw new ToolException(name + " has to be an even number.");
		}

		return (int) value;
	}
}
