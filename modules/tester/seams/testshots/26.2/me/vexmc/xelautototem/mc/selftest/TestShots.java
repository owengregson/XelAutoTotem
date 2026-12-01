package me.vexmc.xelautototem.mc.selftest;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/**
 * Self-test seam: saving a screenshot the way the screenshot key does. From
 * 26.2 the game no longer hands out its main render target, and takes the
 * screenshot itself when asked.
 */
public final class TestShots {
	private TestShots() {
	}

	/** Writes the frame on screen to the instance's screenshots folder. */
	public static void take(Minecraft mc) {
		Screenshot.grab(mc, false);
	}
}
