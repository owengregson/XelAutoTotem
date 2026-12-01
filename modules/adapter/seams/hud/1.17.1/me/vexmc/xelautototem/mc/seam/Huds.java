package me.vexmc.xelautototem.mc.seam;

import java.util.function.Consumer;

import me.vexmc.xelautototem.kernel.port.Canvas;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;

/**
 * Seam: a hook into the HUD. Up to 1.21.5 that is Fabric's HudRenderCallback.
 * The lambda leaves its parameter types to the compiler, so this one file
 * serves both the PoseStack and the GuiGraphics versions of the callback.
 */
public final class Huds {
	private Huds() {
	}

	public static void register(Consumer<Canvas> painter) {
		HudRenderCallback.EVENT.register((graphics, delta) -> painter.accept(new McCanvas(graphics)));
	}
}
