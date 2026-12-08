package me.vexmc.xelautototem.mc.selftest;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/**
 * Self-test seam: saving a screenshot the way the screenshot key does. From
 * 1.21.6 a named screenshot also says by how much to shrink the picture.
 */
public final class TestShots {
	private TestShots() {
	}

	/** Writes the frame on screen to the instance's screenshots folder. */
	public static void take(Minecraft mc) {
		Screenshot.grab(mc.gameDirectory, mc.getMainRenderTarget(), message -> { });
	}

	/**
	 * The same under a file name of the caller's choosing. The game names a
	 * screenshot after the second it was taken in, which cannot tell the
	 * frames of a recording apart.
	 */
	public static void take(Minecraft mc, String fileName) {
		Screenshot.grab(mc.gameDirectory, fileName, mc.getMainRenderTarget(), 1, message -> { });
	}
}
