package me.vexmc.xelautototem.mc.seam;

import net.minecraft.client.renderer.texture.DynamicTexture;

/** Seam: making a texture whose pixels the mod supplies. */
public final class Textures {
	private Textures() {
	}

	public static DynamicTexture create(int width, int height) {
		return new DynamicTexture(width, height, false);
	}
}
