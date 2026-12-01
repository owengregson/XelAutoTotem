package me.vexmc.xelautototem.mc;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/**
 * Gives Mod Menu a "configure" button for the mod. Only ever loaded when Mod
 * Menu is installed and asks for it.
 *
 * Mod Menu may ask for this object before the adapter has started, so nothing
 * is looked up until the button is actually pressed.
 */
public final class McModMenu implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return parent -> Hooks.core() == null ? parent : new XatScreen(parent, Hooks.core());
	}
}
