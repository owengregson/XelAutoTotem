package me.vexmc.xelautototem.mc.seam;

import net.minecraft.world.entity.player.Inventory;

/** Seam: the held hotbar slot. Behind accessors from 1.21.5. */
public final class Hotbar {
	private Hotbar() {
	}

	public static int selected(Inventory inventory) {
		return inventory.getSelectedSlot();
	}

	public static void select(Inventory inventory, int slot) {
		inventory.setSelectedSlot(slot);
	}
}
