package me.vexmc.xelautototem.mc;

import org.lwjgl.system.MemoryUtil;

import com.mojang.blaze3d.platform.NativeImage;

import me.vexmc.xelautototem.kernel.port.PixelImage;
import me.vexmc.xelautototem.mixin.NativeImageAccessor;
import me.vexmc.xelautototem.mc.seam.Ids;
import me.vexmc.xelautototem.mc.seam.Textures;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;

/**
 * The one texture the painted settings screen is shown through.
 *
 * The kernel paints the screen into a {@link PixelImage}. This keeps a game
 * texture of the same size registered under a fixed id and copies the picture
 * into it whenever the picture has changed, so that a canvas only has to draw
 * that id.
 */
public final class UiTexture {
	public static final String NAMESPACE = "xelautototem";
	public static final String PATH = "settings_screen";

	private static DynamicTexture texture;
	private static int width;
	private static int height;
	private static PixelImage shown;
	private static long shownRevision = -1;

	private UiTexture() {
	}

	/** Makes sure the texture holds the picture as it is now. Call on the render thread, before drawing it. */
	public static void show(PixelImage image) {
		int w = image.width();
		int h = image.height();
		if (texture == null || w != width || h != height) {
			texture = Textures.create(w, h);
			width = w;
			height = h;
			shown = null;
			// Registering under an id already in use closes the texture it replaces.
			Minecraft.getInstance().getTextureManager().register(Ids.of(NAMESPACE, PATH), texture);
		}
		if (shown == image && shownRevision == image.revision()) {
			return;
		}
		NativeImage pixels = texture.getPixels();
		if (pixels == null) {
			return;
		}
		// The picture is already in the byte order the game's images use, so it
		// goes across as one block.
		long address = ((NativeImageAccessor) (Object) pixels).xelautototem$pixels();
		MemoryUtil.memIntBuffer(address, w * h).put(image.pixels(), 0, w * h);
		texture.upload();
		shown = image;
		shownRevision = image.revision();
	}
}
