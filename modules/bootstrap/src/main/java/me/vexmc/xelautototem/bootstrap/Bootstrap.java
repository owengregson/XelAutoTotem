package me.vexmc.xelautototem.bootstrap;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import net.fabricmc.api.ClientModInitializer;

/**
 * Client entrypoint. Loads the adapter for the running Minecraft version and
 * starts it.
 *
 * Whatever goes wrong here is logged and swallowed: an auto-totem mod that
 * cannot start must leave the game exactly as it found it.
 */
public final class Bootstrap implements ClientModInitializer {
	// Log4j's API has been on the game's classpath on every supported version.
	private static final Logger LOGGER = LogManager.getLogger("XelAutoTotem");

	private static AdapterEntry adapter;
	private static boolean attempted;

	@Override
	public void onInitializeClient() {
		AdapterEntry entry = adapter();
		if (entry == null) {
			return;
		}
		try {
			entry.start();
		} catch (Throwable t) {
			LOGGER.error("[XelAutoTotem] The adapter failed to start; the mod is disabled for this session.", t);
		}
	}

	/** The adapter for this game, or null when this Minecraft version is not supported. */
	public static synchronized AdapterEntry adapter() {
		if (attempted) {
			return adapter;
		}
		attempted = true;

		AdapterResolver.Resolution resolution = AdapterResolver.resolve();
		if (!resolution.supported()) {
			LOGGER.warn("[XelAutoTotem] Disabled: {}.", resolution.problem());
			return null;
		}
		if (!resolution.mixins().isEmpty() && !MixinReport.consulted()) {
			// Mixin never asked MixinGate for the mixins, so none of them exist
			// and the adapter would be calling into hooks that are not there.
			LOGGER.warn("[XelAutoTotem] Disabled: Mixin did not load xelautototem.mixins.json, so the mod's hooks are missing.");
			return null;
		}
		try {
			Class<?> type = Class.forName(resolution.entryClass(), true, Bootstrap.class.getClassLoader());
			adapter = (AdapterEntry) type.getDeclaredConstructor().newInstance();
			LOGGER.info("[XelAutoTotem] Minecraft {} -> adapter {}", resolution.minecraft(), resolution.id());
		} catch (Throwable t) {
			LOGGER.error("[XelAutoTotem] Could not load adapter " + resolution.id()
					+ " for Minecraft " + resolution.minecraft() + "; the mod is disabled for this session.", t);
		}
		return adapter;
	}
}
