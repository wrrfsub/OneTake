package io.github.wrrfsub.onetake.video;

/** A filmed shot. */
public record Take(String name, int width, int height, int fps, int frames) {
	public double seconds() {
		return (double) frames / fps;
	}
}
