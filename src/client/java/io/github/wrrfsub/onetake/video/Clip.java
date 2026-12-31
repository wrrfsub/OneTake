package io.github.wrrfsub.onetake.video;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.Optional;

import io.github.wrrfsub.onetake.project.Fade;

/**
 * The start of a take as it's used in a finished video.
 *
 * @param card shown over the take, as big as the video
 */
public record Clip(Path take, double length, Fade fadeIn, Fade fadeOut, Optional<BufferedImage> card) {
}
