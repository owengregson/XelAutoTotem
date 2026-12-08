package me.vexmc.xelautototem.mc.selftest;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/**
 * Self-test seam: saving a screenshot the way the screenshot key does. From
 * 26.2 the main render target belongs to the game renderer, and the game
 * takes an unnamed screenshot itself when asked.
 */
public final class TestShots {
	private TestShots() {
	}

	/** Writes the frame on screen to the instance's screenshots folder. */
	public static void take(Minecraft mc) {
		Screenshot.grab(mc, false);
	}

	/**
	 * The same under a file name of the caller's choosing. The game names a
	 * screenshot after the second it was taken in, which cannot tell the
	 * frames of a recording apart.
	 */
	public static void take(Minecraft mc, String fileName) {
		Screenshot.grab(mc.gameDirectory, fileName, mc.gameRenderer.mainRenderTarget(), 1, message -> { });
	}
}
