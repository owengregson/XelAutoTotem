package me.vexmc.xelautototem.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.client.MouseHandler;

/** Reaches the handler the game runs when the windowing library reports a cursor move. Private up to 26.2. */
@Mixin(MouseHandler.class)
public interface MouseHandlerInvoker {
	@Invoker("onMove")
	void xelautototem$onMove(long window, double x, double y);
}
