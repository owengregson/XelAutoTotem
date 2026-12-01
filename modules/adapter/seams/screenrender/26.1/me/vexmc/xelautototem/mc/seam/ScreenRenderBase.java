package me.vexmc.xelautototem.mc.seam;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import me.vexmc.xelautototem.kernel.port.Canvas;
import net.minecraft.client.gui.screens.Screen;

/**
 * Seam: the draw half of the settings screen.
 *
 * From 26.1 a screen no longer renders: it extracts render state, which the
 * game draws later. The automatic background is switched off as before.
 */
public abstract class ScreenRenderBase extends Screen {
	protected ScreenRenderBase(String title) {
		super(Texts.literal(title));
	}

	/** Draws the whole screen. Coordinates are GUI-scaled. */
	protected abstract void paint(Canvas canvas, int mouseX, int mouseY);

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		paint(new McCanvas(graphics), mouseX, mouseY);
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
	}
}
