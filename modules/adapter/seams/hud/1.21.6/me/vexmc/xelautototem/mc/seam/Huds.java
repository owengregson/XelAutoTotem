package me.vexmc.xelautototem.mc.seam;

import java.util.function.Consumer;

import me.vexmc.xelautototem.kernel.port.Canvas;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;

/**
 * Seam: a hook into the HUD. 1.21.6 replaced the single callback with a
 * registry of named elements. The lambda leaves its parameter types to the
 * compiler, so this file also serves 26.1, where the element extracts render
 * state instead of drawing.
 */
public final class Huds {
	private Huds() {
	}

	public static void register(Consumer<Canvas> painter) {
		HudElementRegistry.addLast(Ids.of("xelautototem", "hud"),
				(graphics, delta) -> painter.accept(new McCanvas(graphics)));
	}
}
