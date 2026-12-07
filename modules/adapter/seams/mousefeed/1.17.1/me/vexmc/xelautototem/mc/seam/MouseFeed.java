package me.vexmc.xelautototem.mc.seam;

import me.vexmc.xelautototem.mixin.MouseHandlerInvoker;
import net.minecraft.client.Minecraft;

/**
 * Seam: telling the game that the cursor has moved.
 *
 * Warping the cursor only asks the operating system to move it; the game
 * finds out when the move is echoed back as an ordinary mouse event. That
 * echo cannot be relied on. Wayland refuses to move the cursor at all, and no
 * events reach a window while the session is locked. So the adapter also
 * delivers the move straight to the handler the echo would have reached. When
 * the echo does arrive it carries a position the game already knows.
 */
public final class MouseFeed {
	private MouseFeed() {
	}

	public static void moved(Minecraft mc, double x, double y) {
		((MouseHandlerInvoker) mc.mouseHandler).xelautototem$onMove(Windows.handle(mc.getWindow()), x, y);
	}
}
