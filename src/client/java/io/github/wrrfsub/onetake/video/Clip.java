package io.github.wrrfsub.onetake.video;

import java.nio.file.Path;
import java.util.Optional;

/** A part of a take as it's used in a finished video. Times are in seconds. */
public record Clip(Take take, double start, double length, double fadeIn, double fadeOut, Optional<Path> picture) {
}
