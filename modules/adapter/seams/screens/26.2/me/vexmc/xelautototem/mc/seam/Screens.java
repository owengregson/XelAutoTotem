package me.vexmc.xelautototem.mc.seam;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** Seam: the current screen. 26.2 moved it from Minecraft to Gui. */
public final class Screens {
	private Screens() {
	}

	public static Screen current(Minecraft mc) {
		return mc.gui.screen();
	}

	/** Shows a screen. Null returns to the game. */
	public static void show(Minecraft mc, Screen screen) {
		mc.gui.setScreen(screen);
	}
}
