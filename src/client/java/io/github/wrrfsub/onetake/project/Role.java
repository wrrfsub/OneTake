package io.github.wrrfsub.onetake.project;

/**
 * Somebody who is in a shot because their movement was recorded.
 *
 * @param performance name of the recording
 * @param start where in the recording the shot starts, in seconds
 */
public record Role(String performance, double start) {
}
