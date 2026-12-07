package me.vexmc.xelautototem.mixin.selftest;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;

/**
 * Self-test only: presses "Create New World" on the create-world screen.
 * Stripped from the released jar together with the rest of the self-test.
 */
@Mixin(CreateWorldScreen.class)
public interface CreateWorldScreenInvoker {
	@Invoker("onCreate")
	void xelautototem$onCreate();
}
