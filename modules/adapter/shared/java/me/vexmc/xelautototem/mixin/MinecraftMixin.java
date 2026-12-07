package me.vexmc.xelautototem.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import me.vexmc.xelautototem.mc.Hooks;
import net.minecraft.client.Minecraft;

/**
 * A call at the top of every frame.
 *
 * {@code runTick} has had this name and shape on every version since long
 * before 1.17. It runs once per frame, before the game polls input for that
 * frame's ticks and draws, which is exactly when a hand moves a mouse.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
	@Inject(method = "runTick", at = @At("HEAD"))
	private void xelautototem$frame(boolean advanceGameTime, CallbackInfo ci) {
		Hooks.frame();
	}
}
