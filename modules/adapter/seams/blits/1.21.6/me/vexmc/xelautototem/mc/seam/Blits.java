package me.vexmc.xelautototem.mc.seam;

import me.vexmc.xelautototem.mc.UiTexture;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Seam: drawing the settings-screen texture through GuiGraphics, pixel for
 * pixel. From 1.21.6 GUI drawing is two-dimensional throughout: the matrix
 * stack is 3 by 2, and a textured quad is given by its corners and the part
 * of the texture between them.
 */
public final class Blits {
	private Blits() {
	}

	/**
	 * @param x        left edge in real pixels
	 * @param y        top edge in real pixels
	 * @param guiScale real pixels per GUI unit, undone here so the texture is not stretched
	 */
	public static void draw(GuiGraphics graphics, int x, int y, int width, int height, double guiScale) {
		float inverse = (float) (1.0 / guiScale);
		graphics.pose().pushMatrix();
		graphics.pose().scale(inverse, inverse);
		graphics.blit(Ids.of(UiTexture.NAMESPACE, UiTexture.PATH), x, y, x + width, y + height, 0f, 1f, 0f, 1f);
		graphics.pose().popMatrix();
	}
}
