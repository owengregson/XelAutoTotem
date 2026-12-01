package me.vexmc.xelautototem.mc.seam;

import net.minecraft.client.Minecraft;

/**
 * Seam: telling the game that the cursor has moved. From 26.3 the handler is
 * public and also takes the relative motion, which only matters while the
 * mouse is grabbed for looking around, so it is zero here. See the 1.17.1
 * variant for why this is done at all.
 */
public final class MouseFeed {
	private MouseFeed() {
	}

	public static void moved(Minecraft mc, double x, double y) {
		mc.mouseHandler.onMove(Windows.handle(mc.getWindow()), x, y, 0, 0);
	}
}
