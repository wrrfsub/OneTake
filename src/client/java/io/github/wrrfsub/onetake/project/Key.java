package io.github.wrrfsub.onetake.project;

import io.github.wrrfsub.onetake.camera.Keyframe;

/** @param at seconds after the start of the shot */
public record Key(double at, Keyframe view) {
}
