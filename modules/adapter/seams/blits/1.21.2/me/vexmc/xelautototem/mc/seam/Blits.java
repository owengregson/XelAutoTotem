package me.vexmc.xelautototem.mc.seam;

import me.vexmc.xelautototem.mc.UiTexture;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;

/**
 * Seam: drawing the settings-screen texture through GuiGraphics, pixel for
 * pixel. From 1.21.2 to 1.21.5 the call names the render type to draw with,
 * and that render type looks after blending.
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
		graphics.pose().pushPose();
		graphics.pose().scale(inverse, inverse, 1f);
		graphics.blit(RenderType::guiTextured, Ids.of(UiTexture.NAMESPACE, UiTexture.PATH), x, y, 0f, 0f, width, height,
				width, height);
		graphics.pose().popPose();
	}
}
