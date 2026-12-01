package me.vexmc.xelautototem.mc.seam;

import net.minecraft.world.entity.player.Inventory;

/** Seam: the held hotbar slot. A public field up to 1.21.4. */
public final class Hotbar {
	private Hotbar() {
	}

	public static int selected(Inventory inventory) {
		return inventory.selected;
	}

	public static void select(Inventory inventory, int slot) {
		inventory.selected = slot;
	}
}
