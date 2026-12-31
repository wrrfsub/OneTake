package io.github.wrrfsub.onetake.video;

import io.github.wrrfsub.onetake.project.Shot;
import io.github.wrrfsub.onetake.project.VideoSize;

/** A filmed shot. */
public record Take(Shot shot, VideoSize size, int frames) {
	public double seconds() {
		return (double) frames / size.fps();
	}

	public boolean shows(Shot shot, VideoSize size) {
		return this.shot.looksLike(shot) && this.size.equals(size);
	}
}
