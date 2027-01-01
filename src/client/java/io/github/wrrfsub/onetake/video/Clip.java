package io.github.wrrfsub.onetake.video;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.Optional;

import io.github.wrrfsub.onetake.project.Fade;
import io.github.wrrfsub.onetake.project.Look;
import io.github.wrrfsub.onetake.project.Sound;
import io.github.wrrfsub.onetake.project.Text;
import io.github.wrrfsub.onetake.project.Transition;

/**
 * The start of a take as it's used in a finished video.
 *
 * @param card shown over the take, as big as the video
 * @param text when and how the card comes into the picture
 * @param transition how the clip starts, and {@code next} how the one after it does
 */
public record Clip(Path take, double length, Fade fadeIn, Fade fadeOut, Optional<BufferedImage> card, Text text, Look look, Sound sound,
		Transition transition, Transition next) {
}
