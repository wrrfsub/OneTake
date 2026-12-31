package io.github.wrrfsub.onetake.editor;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;

/** Hides the mouse while the player looks around, so that it can't hit the edge of the screen. */
final class MouseLock {
	private static final int DISABLED = 212_995;
	private static final int NORMAL = 212_993;

	private boolean locked;
	private double x;
	private double y;

	void lock() {
		MouseHandler mouse = Minecraft.getInstance().mouseHandler;
		x = mouse.xpos();
		y = mouse.ypos();
		locked = true;
		set(true);
	}

	void unlock() {
		if (locked) {
			locked = false;
			set(false);
			Minecraft.getInstance().mouseHandler.setIgnoreFirstMove();
		}
	}

	boolean isLocked() {
		return locked;
	}

	/** 26.2 has one method for both directions, 26.3 has two. */
	private void set(boolean grab) {
		Window window = Minecraft.getInstance().getWindow();
		Method method = Arrays.stream(InputConstants.class.getMethods())
				.filter(candidate -> candidate.getName().equals("grabOrReleaseMouse") || candidate.getName().equals(grab ? "grabMouse" : "releaseMouse"))
				.findFirst().orElseThrow();

		try {
			if (method.getParameterCount() == 4) {
				method.invoke(null, window, grab ? DISABLED : NORMAL, x, y);
			} else {
				method.invoke(null, window, x, y);
			}
		} catch (IllegalAccessException | InvocationTargetException e) {
			throw new IllegalStateException("Can't hide the mouse", e);
		}
	}
}
