package io.github.wrrfsub.onetake.studio;

import java.util.OptionalDouble;

import io.github.wrrfsub.onetake.camera.CameraPose;

/**
 * @param timeOfDay in ticks, or empty to keep the time of the world
 * @param second how much time has gone by since the start of the shot
 * @param worldSecond how much time has gone by in the world since the start of the shot
 * @param step how much time goes by in the world before this frame, in seconds
 */
public record Frame(CameraPose pose, OptionalDouble timeOfDay, double second, double worldSecond, double step, boolean captured) {
}
