package me.vexmc.xelautototem.mc.seam;

import me.vexmc.xelautototem.mc.UiTexture;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Seam: drawing the settings-screen texture, pixel for pixel. From 26.1 the
 * request goes to GuiGraphicsExtractor, which records it for the renderer to
 * draw later in the frame; the call itself is as it was from 1.21.6.
 */
public final class Blits {
	private Blits() {
	}

	/**
	 * @param x        left edge in real pixels
	 * @param y        top edge in real pixels
	 * @param guiScale real pixels per GUI unit, undone here so the texture is not stretched
	 */
	public static void draw(GuiGraphicsExtractor graphics, int x, int y, int width, int height, double guiScale) {
		float inverse = (float) (1.0 / guiScale);
		graphics.pose().pushMatrix();
		graphics.pose().scale(inverse, inverse);
		graphics.blit(Ids.of(UiTexture.NAMESPACE, UiTexture.PATH), x, y, x + width, y + height, 0f, 1f, 0f, 1f);
		graphics.pose().popMatrix();
	}
}
