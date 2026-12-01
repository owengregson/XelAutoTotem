package me.vexmc.xelautototem.mc.mixin.selftest;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.MouseHandler;

/**
 * Self-test only: in a background run the game never grabs the mouse.
 *
 * When the player is in a world with no screen open, the game grabs the
 * mouse: it confines the pointer to the window's rectangle and puts it back
 * in the middle every frame. Both act on the one pointer the whole session
 * shares, so a test game doing this on a hidden desktop traps the pointer of
 * whoever is using the computer inside an invisible rectangle. Releasing the
 * grab moves the pointer too.
 *
 * With the grab cancelled the game simply stays in its not-grabbed state. The
 * camera does not follow the mouse, which no scenario needs.
 */
@Mixin(MouseHandler.class)
public abstract class MouseGrabMixin {
	private static final boolean BACKGROUND = Boolean.getBoolean("xelautototem.selftest.background");

	@Inject(method = "grabMouse", at = @At("HEAD"), cancellable = true)
	private void xat$noGrab(CallbackInfo ci) {
		if (BACKGROUND) {
			ci.cancel();
		}
	}

	@Inject(method = "releaseMouse", at = @At("HEAD"), cancellable = true)
	private void xat$noRelease(CallbackInfo ci) {
		if (BACKGROUND) {
			ci.cancel();
		}
	}
}
