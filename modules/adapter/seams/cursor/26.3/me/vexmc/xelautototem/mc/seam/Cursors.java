package me.vexmc.xelautototem.mc.seam;

import org.lwjgl.sdl.SDLMouse;

import com.mojang.blaze3d.platform.Window;

/**
 * Seam: moving the real cursor. 26.3 replaced GLFW with SDL as the game's
 * windowing library, so the warp is an SDL call. It is the same call the game
 * makes itself when it centres the cursor on opening a screen.
 */
public final class Cursors {
	private Cursors() {
	}

	/** Asks the operating system to put the cursor at a position in window coordinates. */
	public static void warp(Window window, double x, double y) {
		SDLMouse.SDL_WarpMouseInWindow(Windows.handle(window), (float) x, (float) y);
	}
}
