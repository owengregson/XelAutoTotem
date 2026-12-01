package me.vexmc.xelautototem.mc.seam;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;

import me.vexmc.xelautototem.mc.UiTexture;
import net.minecraft.client.gui.GuiComponent;
import net.minecraft.client.renderer.GameRenderer;

/**
 * Seam: drawing the settings-screen texture, pixel for pixel. Up to 1.19.4 a
 * GUI draws through a PoseStack and sets the shader, the texture and the
 * blending itself before each textured quad.
 */
public final class Blits {
	private Blits() {
	}

	/**
	 * @param x        left edge in real pixels
	 * @param y        top edge in real pixels
	 * @param guiScale real pixels per GUI unit, undone here so the texture is not stretched
	 */
	public static void draw(PoseStack pose, int x, int y, int width, int height, double guiScale) {
		float inverse = (float) (1.0 / guiScale);
		RenderSystem.setShader(GameRenderer::getPositionTexShader);
		RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
		RenderSystem.setShaderTexture(0, Ids.of(UiTexture.NAMESPACE, UiTexture.PATH));
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		pose.pushPose();
		pose.scale(inverse, inverse, 1f);
		GuiComponent.blit(pose, x, y, 0f, 0f, width, height, width, height);
		pose.popPose();
	}
}
