package me.vexmc.xelautototem.mc.seam;

import net.minecraft.client.gui.GuiGraphics;

import me.vexmc.xelautototem.kernel.port.Canvas;
import net.minecraft.client.gui.screens.Screen;

/**
 * Seam: the draw half of the settings screen.
 *
 * 1.20 and 1.20.1 draw through GuiGraphics. The background is still the
 * screen's own business.
 */
public abstract class ScreenRenderBase extends Screen {
	protected ScreenRenderBase(String title) {
		super(Texts.literal(title));
	}

	/** Draws the whole screen. Coordinates are GUI-scaled. */
	protected abstract void paint(Canvas canvas, int mouseX, int mouseY);

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
		paint(new McCanvas(graphics), mouseX, mouseY);
	}
}
