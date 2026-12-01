package me.vexmc.xelautototem.mc.selftest;

import me.vexmc.xelautototem.mc.seam.Screens;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;

/** Self-test seam: opening the create-world screen. Up to 1.18.1 the screen is built by a factory and shown by hand. */
public final class TestWorlds {
	private TestWorlds() {
	}

	public static void openCreateScreen(Minecraft mc) {
		Screens.show(mc, CreateWorldScreen.create(null));
	}
}
