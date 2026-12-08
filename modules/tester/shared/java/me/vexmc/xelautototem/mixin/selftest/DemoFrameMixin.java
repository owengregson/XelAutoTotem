package me.vexmc.xelautototem.mixin.selftest;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import me.vexmc.xelautototem.mc.selftest.Demo;
import net.minecraft.client.Minecraft;

/**
 * Self-test only: tells the demo recorder that a frame is starting.
 *
 * A client tick comes twenty times a second, which is too coarse to show a
 * cursor crossing the inventory in a quarter of a second. At the top of a
 * frame the picture of the frame before is complete, so that is when the
 * recorder saves it. Outside a demo run the call returns at once.
 */
@Mixin(Minecraft.class)
public abstract class DemoFrameMixin {
	@Inject(method = "runTick", at = @At("HEAD"))
	private void xelautototem$demoFrame(boolean advanceGameTime, CallbackInfo ci) {
		Demo.frame();
	}
}
