package io.github.wrrfsub.onetake.project;

/** @param motionBlur whether fast things get blurred, which takes several times as long to film */
public record VideoSize(int width, int height, int fps, boolean motionBlur) {
	public static final VideoSize FULL_HD = new VideoSize(1920, 1080, 60, false);

	public double aspect() {
		return (double) width / height;
	}
}
