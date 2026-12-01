package me.vexmc.xelautototem.mc.selftest;

import me.vexmc.xelautototem.mc.seam.Screens;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;

/** Self-test seam: opening the create-world screen. 1.21.9 takes a callback for "cancel" instead of a parent screen. */
public final class TestWorlds {
	private TestWorlds() {
	}

	public static void openCreateScreen(Minecraft mc) {
		CreateWorldScreen.openFresh(mc, () -> Screens.show(mc, new net.minecraft.client.gui.screens.TitleScreen()));
	}
}
