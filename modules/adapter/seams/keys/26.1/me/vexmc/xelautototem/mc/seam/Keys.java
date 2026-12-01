package me.vexmc.xelautototem.mc.seam;

import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;

/** Seam: key mappings. With 26.1 Fabric API took Mojang's name for its helper. */
public final class Keys {
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Ids.of("xelautototem", "main"));

	private Keys() {
	}

	/**
	 * @param name       translation key of the mapping
	 * @param defaultKey GLFW key code, or -1 for unbound
	 */
	public static KeyMapping register(String name, int defaultKey) {
		return KeyMappingHelper.registerKeyMapping(new KeyMapping(name, defaultKey, CATEGORY));
	}
}
