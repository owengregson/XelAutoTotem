package me.vexmc.xelautototem.mc.seam;

import me.vexmc.xelautototem.mixin.ContainerScreenAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;

/** Seam: container clicks. 26.1 renamed ClickType to ContainerInput and the method that sends one. */
public final class Clicks {
	private Clicks() {
	}

	/** Swaps a slot with a hotbar slot or the off hand (button 40), with no screen involved. */
	public static void swapDirect(Minecraft mc, int containerId, int slotId, int button) {
		mc.gameMode.handleContainerInput(containerId, slotId, button, ContainerInput.SWAP, mc.player);
	}

	/** The same swap, the way the open screen performs it for a key press over a slot. */
	public static void swapOnScreen(AbstractContainerScreen<?> screen, Slot slot, int button) {
		((ContainerScreenAccessor) screen).xelautototem$slotClicked(slot, slot.index, button, ContainerInput.SWAP);
	}

	/** A left click on a slot: pick up, put down or exchange with the cursor. */
	public static void pickupOnScreen(AbstractContainerScreen<?> screen, Slot slot) {
		((ContainerScreenAccessor) screen).xelautototem$slotClicked(slot, slot.index, 0, ContainerInput.PICKUP);
	}
}
