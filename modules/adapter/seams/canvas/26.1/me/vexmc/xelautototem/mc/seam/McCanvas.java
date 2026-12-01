package me.vexmc.xelautototem.mc.seam;

import com.mojang.blaze3d.platform.Window;

import me.vexmc.xelautototem.kernel.port.Canvas;
import me.vexmc.xelautototem.kernel.port.PixelImage;
import me.vexmc.xelautototem.mc.UiTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Seam: the kernel's canvas over GuiGraphicsExtractor. From 26.1 a GUI no
 * longer draws; it describes what should be drawn and the renderer does the
 * rest, on whichever graphics backend is active.
 */
public final class McCanvas implements Canvas {
	private final GuiGraphicsExtractor graphics;
	private final Font font;
	private final Window window;

	public McCanvas(GuiGraphicsExtractor graphics) {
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
		graphics.text(font, text, x, y, argb, shadow);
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
