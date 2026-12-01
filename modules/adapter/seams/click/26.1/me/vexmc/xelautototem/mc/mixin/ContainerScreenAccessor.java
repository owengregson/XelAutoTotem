package me.vexmc.xelautototem.mc.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;

/**
 * Reads where a container screen has put itself and which slot it considers
 * hovered, and reaches the handler the screen runs for a click or key press on
 * a slot. 26.1 renamed ClickType to ContainerInput.
 */
@Mixin(AbstractContainerScreen.class)
public interface ContainerScreenAccessor {
	@Accessor("leftPos")
	int xat$leftPos();

	@Accessor("topPos")
	int xat$topPos();

	@Accessor("hoveredSlot")
	Slot xat$hoveredSlot();

	@Invoker("slotClicked")
	void xat$slotClicked(Slot slot, int slotId, int button, ContainerInput type);
}
