package me.vexmc.xelautototem.mc.seam;

import com.mojang.blaze3d.vertex.PoseStack;

import me.vexmc.xelautototem.kernel.port.Canvas;
import net.minecraft.client.gui.screens.Screen;

/**
 * Seam: the draw half of the settings screen.
 *
 * Up to 1.19.4 a screen draws through a PoseStack, and nothing is drawn
 * behind it unless the screen does so itself.
 */
public abstract class ScreenRenderBase extends Screen {
	protected ScreenRenderBase(String title) {
		super(Texts.literal(title));
	}

	/** Draws the whole screen. Coordinates are GUI-scaled. */
	protected abstract void paint(Canvas canvas, int mouseX, int mouseY);

	@Override
	public void render(PoseStack pose, int mouseX, int mouseY, float delta) {
		paint(new McCanvas(pose), mouseX, mouseY);
	}
}
