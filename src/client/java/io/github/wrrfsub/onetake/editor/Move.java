package io.github.wrrfsub.onetake.editor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import io.github.wrrfsub.onetake.camera.CameraPose;
import io.github.wrrfsub.onetake.camera.Keyframe;

/** Ready-made camera movements that start from what the player sees. */
enum Move {
	ORBIT(Icon.ORBIT, 8) {
		@Override
		Keyframe view(CameraPose pose, Vec3 focus, double progress) {
			Vec3 offset = pose.position().subtract(focus);
			double angle = Math.toRadians(180 * progress);
			Vec3 turned = new Vec3(
					offset.x * Math.cos(angle) - offset.z * Math.sin(angle), offset.y,
					offset.x * Math.sin(angle) + offset.z * Math.cos(angle));
			return new Keyframe(focus.add(turned), focus, pose.fov());
		}
	},
	PUSH_IN(Icon.ZOOM_IN, 5) {
		@Override
		Keyframe view(CameraPose pose, Vec3 focus, double progress) {
			return new Keyframe(pose.position().lerp(focus, 0.55 * progress), focus, pose.fov());
		}
	},
	PULL_OUT(Icon.ZOOM_OUT, 6) {
		@Override
		Keyframe view(CameraPose pose, Vec3 focus, double progress) {
			Vec3 back = pose.position().subtract(focus).scale(1.2 * progress);
			return new Keyframe(pose.position().add(back).add(0, back.length() * 0.35, 0), focus, pose.fov());
		}
	},
	RISE(Icon.UP, 6) {
		@Override
		Keyframe view(CameraPose pose, Vec3 focus, double progress) {
			double height = Math.max(8, pose.position().distanceTo(focus) * 0.8);
			return new Keyframe(pose.position().add(0, height * progress, 0), focus, pose.fov());
		}
	},
	SLIDE(Icon.RIGHT, 5) {
		@Override
		Keyframe view(CameraPose pose, Vec3 focus, double progress) {
			double yaw = Math.toRadians(pose.yaw());
			double length = Math.max(3, pose.position().distanceTo(focus) * 0.7);
			Vec3 along = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw)).scale(length * (progress - 0.5));
			return new Keyframe(pose.position().add(along), focus.add(along), pose.fov());
		}
	};

	private static final int KEYS = 5;

	private final Icon icon;
	private final double seconds;

	Move(Icon icon, double seconds) {
		this.icon = icon;
		this.seconds = seconds;
	}

	abstract Keyframe view(CameraPose pose, Vec3 focus, double progress);

	/** @param focus what the camera looks at */
	List<Keyframe> views(CameraPose pose, Vec3 focus) {
		List<Keyframe> views = new ArrayList<>();

		for (int i = 0; i < KEYS; i++) {
			views.add(view(pose, focus, (double) i / (KEYS - 1)));
		}

		return views;
	}

	Icon icon() {
		return icon;
	}

	double seconds() {
		return seconds;
	}

	Component label() {
		return Component.translatable("onetake.editor.move." + name().toLowerCase(Locale.ROOT));
	}
}
