package me.vexmc.xelautototem.mc.seam;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Seam: what saves you from death. 1.21.2 made that a component any item can
 * carry, so a data pack or server can hand out totems that are not totems.
 */
public final class Totems {
	private Totems() {
	}

	/**
	 * @param anyDeathProtection count every item with the death-protection component
	 */
	public static boolean isTotem(ItemStack stack, boolean anyDeathProtection) {
		return stack.getItem() == Items.TOTEM_OF_UNDYING
				|| (anyDeathProtection && stack.has(DataComponents.DEATH_PROTECTION));
	}
}
