package io.github.wrrfsub.onetake.video;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.Optional;

import io.github.wrrfsub.onetake.project.Fade;
import io.github.wrrfsub.onetake.project.Look;
import io.github.wrrfsub.onetake.project.Sound;
import io.github.wrrfsub.onetake.project.Text;

/**
 * The start of a take as it's used in a finished video.
 *
 * @param card shown over the take, as big as the video
 * @param style how the card comes into the picture
 */
public record Clip(Path take, double length, Fade fadeIn, Fade fadeOut, Optional<BufferedImage> card, Text.Style style, Look look, Sound sound) {
}
