package me.vexmc.xelautototem.mc.seam;

import com.mojang.blaze3d.platform.Window;

import me.vexmc.xelautototem.kernel.port.Canvas;
import me.vexmc.xelautototem.kernel.port.PixelImage;
import me.vexmc.xelautototem.mc.UiTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Seam: the kernel's canvas over GuiGraphics, which drew every GUI from 1.20 to 1.21.11. */
public final class McCanvas implements Canvas {
	private final GuiGraphics graphics;
	private final Font font;
	private final Window window;

	public McCanvas(GuiGraphics graphics) {
		Minecraft mc = Minecraft.getInstance();
		this.graphics = graphics;
		this.font = mc.font;
		this.window = mc.getWindow();
	}

	@Override
	public int width() {
		return window.getGuiScaledWidth();
	}

	@Override
	public int height() {
		return window.getGuiScaledHeight();
	}

	@Override
	public void fill(int x, int y, int width, int height, int argb) {
		if (width > 0 && height > 0) {
			graphics.fill(x, y, x + width, y + height, argb);
		}
	}

	@Override
	public void text(String text, int x, int y, int argb, boolean shadow) {
		graphics.drawString(font, text, x, y, argb, shadow);
	}

	@Override
	public int textWidth(String text) {
		return font.width(text);
	}

	@Override
	public int lineHeight() {
		return font.lineHeight;
	}

	@Override
	public void clip(int x, int y, int width, int height) {
		// GuiGraphics keeps its own stack of scissor boxes and intersects them.
		graphics.enableScissor(x, y, x + width, y + height);
	}

	@Override
	public void unclip() {
		graphics.disableScissor();
	}

	@Override
	public int pixelWidth() {
		return window.getWidth();
	}

	@Override
	public int pixelHeight() {
		return window.getHeight();
	}

	@Override
	public void image(PixelImage image, int pixelX, int pixelY) {
		UiTexture.show(image);
		Blits.draw(graphics, pixelX, pixelY, image.width(), image.height(), window.getGuiScale());
	}
}
