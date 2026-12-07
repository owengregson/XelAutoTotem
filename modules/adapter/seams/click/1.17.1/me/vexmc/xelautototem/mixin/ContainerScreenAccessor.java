package me.vexmc.xelautototem.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;

/**
 * Reads where a container screen has put itself and which slot it considers
 * hovered, and reaches the handler the screen runs for a click or key press on
 * a slot. The kind of click is a ClickType up to 1.21.11.
 */
@Mixin(AbstractContainerScreen.class)
public interface ContainerScreenAccessor {
	@Accessor("leftPos")
	int xelautototem$leftPos();

	@Accessor("topPos")
	int xelautototem$topPos();

	@Accessor("hoveredSlot")
	Slot xelautototem$hoveredSlot();

	@Invoker("slotClicked")
	void xelautototem$slotClicked(Slot slot, int slotId, int button, ClickType type);
}
