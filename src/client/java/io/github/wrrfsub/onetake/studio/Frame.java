package io.github.wrrfsub.onetake.studio;

import java.util.OptionalDouble;

import io.github.wrrfsub.onetake.camera.CameraPose;

/** @param timeOfDay in ticks, or empty to keep the time of the world */
public record Frame(CameraPose pose, OptionalDouble timeOfDay, boolean captured) {
}
