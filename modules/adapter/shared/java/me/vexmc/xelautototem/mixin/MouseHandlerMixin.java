package me.vexmc.xelautototem.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import me.vexmc.xelautototem.mc.Hooks;
import net.minecraft.client.MouseHandler;

/**
 * Drops the player's own mouse movement and wheel while the mod has the
 * cursor captured.
 *
 * These are the handlers the windowing library calls. Cancelling at their
 * head means the game never learns of the event: no hover change, no drag, no
 * scroll. The handlers take different arguments on different versions, so
 * these callbacks take none; the names have not changed since 1.17.
 *
 * Mouse buttons are handled the same way in a seam of their own, because that
 * handler was renamed.
 */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
	@Inject(method = "onMove", at = @At("HEAD"), cancellable = true)
	private void xelautototem$move(CallbackInfo ci) {
		if (Hooks.blocksMouse()) {
			ci.cancel();
		}
	}

	@Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
	private void xelautototem$scroll(CallbackInfo ci) {
		if (Hooks.blocksMouse()) {
			ci.cancel();
		}
	}
}
