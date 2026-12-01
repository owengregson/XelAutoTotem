package me.vexmc.xelautototem.mc.seam;

import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;

/** Seam: key mappings. Up to 1.21.8 a category is just a translation key. */
public final class Keys {
	private static final String CATEGORY = "key.categories.xelautototem";

	private Keys() {
	}

	/**
	 * @param name       translation key of the mapping
	 * @param defaultKey GLFW key code, or -1 for unbound
	 */
	public static KeyMapping register(String name, int defaultKey) {
		return KeyBindingHelper.registerKeyBinding(new KeyMapping(name, defaultKey, CATEGORY));
	}
}
