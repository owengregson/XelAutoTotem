package me.vexmc.xelautototem.bootstrap;

import com.terraformersmc.modmenu.api.ModMenuApi;

/**
 * Mod Menu integration point.
 *
 * {@code fabric.mod.json} points the {@code modmenu} entrypoint at
 * {@link #INSTANCE}. Fabric Loader only reads that field when Mod Menu asks
 * for it, so this class, and the adapter's Mod Menu code behind it, are never
 * touched on an installation without Mod Menu.
 *
 * The field has to be declared as {@code ModMenuApi}: the loader checks the
 * declared type of the field against the type Mod Menu asks for, not the
 * object in it. Declared as {@code Object} it is rejected, and the configure
 * button never appears.
 */
public final class ModMenuHook {
	public static final ModMenuApi INSTANCE = create();

	private ModMenuHook() {
	}

	private static ModMenuApi create() {
		AdapterEntry entry = Bootstrap.adapter();
		if (entry == null) {
			throw new IllegalStateException("XelAutoTotem has no adapter for this Minecraft version");
		}
		return (ModMenuApi) entry.modMenuApi();
	}
}
