package me.vexmc.xelautototem.mc.seam;

import com.mojang.blaze3d.systems.RenderSystem;

import me.vexmc.xelautototem.mc.UiTexture;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Seam: drawing the settings-screen texture through GuiGraphics, pixel for
 * pixel. This is the form the call had from 1.20 to 1.21.1.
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
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		graphics.pose().pushPose();
		graphics.pose().scale(inverse, inverse, 1f);
		graphics.blit(Ids.of(UiTexture.NAMESPACE, UiTexture.PATH), x, y, 0f, 0f, width, height, width, height);
		graphics.pose().popPose();
	}
}
