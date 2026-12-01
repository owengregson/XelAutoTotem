package me.vexmc.xelautototem.mc.seam;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Seam: what saves you from death. Up to 1.21.1 only the Totem of Undying. */
public final class Totems {
	private Totems() {
	}

	/**
	 * @param anyDeathProtection has no effect on these versions
	 */
	public static boolean isTotem(ItemStack stack, boolean anyDeathProtection) {
		return stack.getItem() == Items.TOTEM_OF_UNDYING;
	}
}
