package me.vexmc.xelautototem.mc.seam;

import me.vexmc.xelautototem.mixin.ContainerScreenAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;

/** Seam: container clicks. Up to 1.21.11 the kind of click is a ClickType. */
public final class Clicks {
	private Clicks() {
	}

	/** Swaps a slot with a hotbar slot or the off hand (button 40), with no screen involved. */
	public static void swapDirect(Minecraft mc, int containerId, int slotId, int button) {
		mc.gameMode.handleInventoryMouseClick(containerId, slotId, button, ClickType.SWAP, mc.player);
	}

	/** The same swap, the way the open screen performs it for a key press over a slot. */
	public static void swapOnScreen(AbstractContainerScreen<?> screen, Slot slot, int button) {
		((ContainerScreenAccessor) screen).xelautototem$slotClicked(slot, slot.index, button, ClickType.SWAP);
	}

	/** A left click on a slot: pick up, put down or exchange with the cursor. */
	public static void pickupOnScreen(AbstractContainerScreen<?> screen, Slot slot) {
		((ContainerScreenAccessor) screen).xelautototem$slotClicked(slot, slot.index, 0, ClickType.PICKUP);
	}
}
