package me.vexmc.xelautototem.mc.selftest;

import com.terraformersmc.modmenu.api.ModMenuApi;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.EntrypointContainer;
import net.minecraft.client.gui.screens.Screen;

/**
 * Self-test only: gets this mod's settings screen out of Mod Menu's own door.
 *
 * It asks Fabric Loader for the {@code modmenu} entrypoints typed as
 * {@code ModMenuApi}, exactly as Mod Menu does. That matters: asked for as
 * plain objects, an entrypoint whose field is declared with the wrong type is
 * handed over anyway, while Mod Menu's request for it fails. An earlier
 * version of this check made that mistake and passed while the configure
 * button was in fact missing.
 */
final class ModMenuProbe {
	private ModMenuProbe() {
	}

	/** The screen Mod Menu would open for this mod, or null if it has none. */
	static Screen settingsScreen(Screen parent) {
		for (EntrypointContainer<ModMenuApi> container
				: FabricLoader.getInstance().getEntrypointContainers("modmenu", ModMenuApi.class)) {
			if (container.getProvider().getMetadata().getId().equals("xelautototem")) {
				return container.getEntrypoint().getModConfigScreenFactory().create(parent);
			}
		}
		throw new IllegalStateException("Mod Menu was given no entrypoint for this mod");
	}
}
