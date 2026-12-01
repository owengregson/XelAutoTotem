package me.vexmc.xelautototem.mc.seam;

import java.util.ArrayDeque;
import java.util.Deque;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;

import me.vexmc.xelautototem.kernel.port.Canvas;
import me.vexmc.xelautototem.kernel.port.PixelImage;
import me.vexmc.xelautototem.mc.UiTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiComponent;

/**
 * Seam: the kernel's canvas over a PoseStack, as GUIs were drawn up to 1.19.4.
 *
 * Drawing is immediate here, so clipping is a GL scissor box. The scissor is
 * in framebuffer pixels with its origin at the bottom left, hence the flip.
 */
public final class McCanvas implements Canvas {
	private final PoseStack pose;
	private final Font font;
	private final Window window;
	private final Deque<int[]> clips = new ArrayDeque<>();

	public McCanvas(PoseStack pose) {
		Minecraft mc = Minecraft.getInstance();
		this.pose = pose;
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
			GuiComponent.fill(pose, x, y, x + width, y + height, argb);
		}
	}

	@Override
	public void text(String text, int x, int y, int argb, boolean shadow) {
		if (shadow) {
			font.drawShadow(pose, text, x, y, argb);
		} else {
			font.draw(pose, text, x, y, argb);
		}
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
		int left = x;
		int top = y;
		int right = x + width;
		int bottom = y + height;
		int[] outer = clips.peek();
		if (outer != null) {
			left = Math.max(left, outer[0]);
			top = Math.max(top, outer[1]);
			right = Math.min(right, outer[2]);
			bottom = Math.min(bottom, outer[3]);
		}
		clips.push(new int[] {left, top, Math.max(left, right), Math.max(top, bottom)});
		apply();
	}

	@Override
	public void unclip() {
		clips.pop();
		apply();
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
		Blits.draw(pose, pixelX, pixelY, image.width(), image.height(), window.getGuiScale());
	}

	private void apply() {
		int[] box = clips.peek();
		if (box == null) {
			RenderSystem.disableScissor();
			return;
		}
		double scale = window.getGuiScale();
		RenderSystem.enableScissor(
				(int) (box[0] * scale),
				(int) ((height() - box[3]) * scale),
				(int) ((box[2] - box[0]) * scale),
				(int) ((box[3] - box[1]) * scale));
	}
}
