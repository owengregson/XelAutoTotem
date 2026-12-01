package me.vexmc.xelautototem.mc.seam;

import com.mojang.blaze3d.platform.Window;

/** Seam: the native handle of the game window. */
public final class Windows {
	private Windows() {
	}

	public static long handle(Window window) {
		return window.getWindow();
	}
}
