package me.vexmc.xelautototem.mc.seam;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.platform.Window;

/** Seam: moving the real cursor. Up to 26.2 the game's window is a GLFW window. */
public final class Cursors {
	private Cursors() {
	}

	/** Asks the operating system to put the cursor at a position in window coordinates. */
	public static void warp(Window window, double x, double y) {
		GLFW.glfwSetCursorPos(Windows.handle(window), x, y);
	}
}
