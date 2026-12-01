package me.vexmc.xelautototem.mc.seam;

import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;

/** Seam: key mappings. 1.21.9 made categories registered objects. */
public final class Keys {
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Ids.of("xelautototem", "main"));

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
