package me.vexmc.xelautototem.mc.selftest;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;

/** Self-test seam: a left click delivered to a screen the way the game delivers one. From 1.21.9 as an event record. */
public final class TestInput {
	private TestInput() {
	}

	/** Press and release at a GUI-scaled position. */
	public static void leftClick(Screen screen, double x, double y) {
		MouseButtonEvent event = new MouseButtonEvent(x, y, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
		screen.mouseClicked(event, false);
		screen.mouseReleased(event);
	}
}
