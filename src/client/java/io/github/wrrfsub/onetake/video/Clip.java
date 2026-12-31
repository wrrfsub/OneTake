package io.github.wrrfsub.onetake.video;

import java.nio.file.Path;
import java.util.Optional;

/** The start of a take as it's used in a finished video. Times are in seconds. */
public record Clip(Path take, double length, double fadeIn, double fadeOut, Optional<Path> picture) {
}
