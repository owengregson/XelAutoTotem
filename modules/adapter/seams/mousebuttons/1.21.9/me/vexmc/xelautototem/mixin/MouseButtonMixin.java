package me.vexmc.xelautototem.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import me.vexmc.xelautototem.mc.Hooks;
import net.minecraft.client.MouseHandler;

/**
 * Drops the player's own mouse clicks while the mod has the cursor captured.
 * 1.21.9 renamed the button handler to onButton.
 */
@Mixin(MouseHandler.class)
public abstract class MouseButtonMixin {
	@Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
	private void xelautototem$button(CallbackInfo ci) {
		if (Hooks.blocksMouse()) {
			ci.cancel();
		}
	}
}
