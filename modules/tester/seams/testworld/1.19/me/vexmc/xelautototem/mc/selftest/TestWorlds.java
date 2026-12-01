package me.vexmc.xelautototem.mc.selftest;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;

/** Self-test seam: opening the create-world screen. From 1.19 the game loads the data packs first and shows the screen itself. */
public final class TestWorlds {
	private TestWorlds() {
	}

	public static void openCreateScreen(Minecraft mc) {
		CreateWorldScreen.openFresh(mc, (net.minecraft.client.gui.screens.Screen) null);
	}
}
