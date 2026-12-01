package me.vexmc.xelautototem.mc.seam;

import net.minecraft.client.gui.GuiGraphics;

import me.vexmc.xelautototem.kernel.port.Canvas;
import net.minecraft.client.gui.screens.Screen;

/**
 * Seam: the draw half of the settings screen.
 *
 * From 1.20.2 the game draws a background (later a blur) behind every screen
 * before asking it to render. The settings screen dims the game itself, so
 * that is switched off here.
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

	@Override
	public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
	}
}
