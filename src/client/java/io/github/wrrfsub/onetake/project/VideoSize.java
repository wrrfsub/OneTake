package io.github.wrrfsub.onetake.project;

public record VideoSize(int width, int height, int fps) {
	public static final VideoSize FULL_HD = new VideoSize(1920, 1080, 60);

	public double aspect() {
		return (double) width / height;
	}
}
