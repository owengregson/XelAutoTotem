package me.vexmc.xelautototem.bootstrap;

import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;
import java.util.Properties;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

/**
 * Decides, once per launch, which adapter serves the running game.
 *
 * The shipped jar holds one adapter per distinct build of the Minecraft-facing
 * code and an index, {@code xelautototem.adapters.properties}, written by the
 * build. This class reads the game version from Fabric Loader and looks it up
 * there. It never guesses: a version that is not in the index gets no adapter,
 * and the mod stays off instead of risking a crash on code compiled for a
 * different game.
 *
 * In a development run there is no index, only the single adapter of the
 * project being run, which lives in the unrelocated package.
 */
public final class AdapterResolver {
	public static final String INDEX = "xelautototem.adapters.properties";
	/** Set to an adapter id (for example {@code v26_3}) to force one on an unlisted version. */
	public static final String OVERRIDE_PROPERTY = "xelautototem.adapter";
	/** Set to {@code true} to keep the mod from loading anything at all, without removing the jar. */
	public static final String DISABLE_PROPERTY = "xelautototem.disabled";

	private static final String ADAPTER_PACKAGE = "me.vexmc.xelautototem.mc";
	private static Resolution cached;

	private AdapterResolver() {
	}

	/** The outcome of resolving. Exactly one of {@link #id()} and {@link #problem()} is set. */
	public static final class Resolution {
		private final String minecraft;
		private final String id;
		private final String entryClass;
		private final String mixinConfig;
		private final String problem;

		private Resolution(String minecraft, String id, String entryClass, String mixinConfig, String problem) {
			this.minecraft = minecraft;
			this.id = id;
			this.entryClass = entryClass;
			this.mixinConfig = mixinConfig;
			this.problem = problem;
		}

		public boolean supported() {
			return problem == null;
		}

		public String minecraft() {
			return minecraft;
		}

		/** Adapter id, {@code dev} in a development run. */
		public String id() {
			return id;
		}

		public String entryClass() {
			return entryClass;
		}

		/** Mixin config to register for this adapter, or null if it has none. */
		public String mixinConfig() {
			return mixinConfig;
		}

		/** Why no adapter applies, or null when one does. */
		public String problem() {
			return problem;
		}
	}

	public static synchronized Resolution resolve() {
		if (cached == null) {
			cached = compute();
		}
		return cached;
	}

	private static Resolution compute() {
		String minecraft = minecraftVersion();
		if (Boolean.getBoolean(DISABLE_PROPERTY)) {
			return new Resolution(minecraft, null, null, null, "switched off with -D" + DISABLE_PROPERTY + "=true");
		}
		Properties index = loadIndex();

		if (index == null) {
			// Development run: the adapter of the project being run, not relocated.
			boolean hasMixins = AdapterResolver.class.getClassLoader().getResource("xelautototem.mc.mixins.json") != null;
			return new Resolution(minecraft, "dev", ADAPTER_PACKAGE + ".McEntry",
					hasMixins ? "xelautototem.mc.mixins.json" : null, null);
		}

		String id = System.getProperty(OVERRIDE_PROPERTY);
		if (id == null || id.isEmpty()) {
			id = lookup(index, minecraft);
		}
		if (id == null) {
			return new Resolution(minecraft, null, null, null,
					"Minecraft " + minecraft + " is not in this build's support matrix ("
							+ index.getProperty("range", "unknown range") + ")");
		}
		if (index.getProperty("adapter." + id + ".built") == null) {
			return new Resolution(minecraft, null, null, null, "Unknown adapter '" + id + "'");
		}
		String mixins = index.getProperty("adapter." + id + ".mixins");
		return new Resolution(minecraft, id, ADAPTER_PACKAGE + "." + id + ".McEntry",
				mixins == null || mixins.isEmpty() ? null : mixins, null);
	}

	private static String lookup(Properties index, String minecraft) {
		String id = index.getProperty("version." + minecraft);
		// Loader reports some releases with a trailing zero ("1.18.0").
		String trimmed = minecraft;
		while (id == null && trimmed.endsWith(".0")) {
			trimmed = trimmed.substring(0, trimmed.length() - 2);
			id = index.getProperty("version." + trimmed);
		}
		return id;
	}

	private static Properties loadIndex() {
		try (InputStream in = AdapterResolver.class.getClassLoader().getResourceAsStream(INDEX)) {
			if (in == null) {
				return null;
			}
			Properties properties = new Properties();
			properties.load(in);
			return properties;
		} catch (IOException e) {
			throw new IllegalStateException("Could not read " + INDEX, e);
		}
	}

	private static String minecraftVersion() {
		Optional<ModContainer> game = FabricLoader.getInstance().getModContainer("minecraft");
		return game.map(container -> container.getMetadata().getVersion().getFriendlyString()).orElse("unknown");
	}
}
