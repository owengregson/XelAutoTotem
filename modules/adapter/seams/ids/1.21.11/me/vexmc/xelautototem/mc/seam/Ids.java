package me.vexmc.xelautototem.mc.seam;

import net.minecraft.resources.Identifier;

/**
 * Seam: a namespaced id. 1.21.11 renamed ResourceLocation to Identifier.
 * Callers take the result with {@code var} so they compile either way.
 */
public final class Ids {
	private Ids() {
	}

	public static Identifier of(String namespace, String path) {
		return Identifier.fromNamespaceAndPath(namespace, path);
	}
}
