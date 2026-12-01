package me.vexmc.xelautototem.mc.selftest;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.gui.screens.Screen;

/** Self-test seam: a left click delivered to a screen the way the game delivers one. Up to 1.21.8 as loose numbers. */
public final class TestInput {
	private TestInput() {
	}

	/** Press and release at a GUI-scaled position. */
	public static void leftClick(Screen screen, double x, double y) {
		screen.mouseClicked(x, y, InputConstants.MOUSE_BUTTON_LEFT);
		screen.mouseReleased(x, y, InputConstants.MOUSE_BUTTON_LEFT);
	}
}
