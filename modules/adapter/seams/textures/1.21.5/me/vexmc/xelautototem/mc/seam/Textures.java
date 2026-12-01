package me.vexmc.xelautototem.mc.seam;

import net.minecraft.client.renderer.texture.DynamicTexture;

/** Seam: making a texture whose pixels the mod supplies. From 1.21.5 a texture carries a label for debugging. */
public final class Textures {
	private Textures() {
	}

	public static DynamicTexture create(int width, int height) {
		return new DynamicTexture("XelAutoTotem settings screen", width, height, false);
	}
}
