package me.vexmc.xelautototem.mc.seam;

import net.minecraft.resources.ResourceLocation;

/**
 * Seam: a namespaced id. Callers take the result with {@code var}, because
 * the type itself was renamed in 1.21.11.
 */
public final class Ids {
	private Ids() {
	}

	public static ResourceLocation of(String namespace, String path) {
		return new ResourceLocation(namespace, path);
	}
}
