package me.vexmc.xelautototem.mc.seam;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** Seam: the current screen. Up to 26.1.2 it lives on Minecraft itself. */
public final class Screens {
	private Screens() {
	}

	public static Screen current(Minecraft mc) {
		return mc.screen;
	}

	/** Shows a screen. Null returns to the game. */
	public static void show(Minecraft mc, Screen screen) {
		mc.setScreen(screen);
	}
}
