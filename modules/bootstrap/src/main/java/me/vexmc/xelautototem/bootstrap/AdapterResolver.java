package me.vexmc.xelautototem.bootstrap;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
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
 * project being run, which lives in the unrelocated packages and lists its
 * mixins in {@code xelautototem.adapter.properties}.
 *
 * Nothing here throws. It is called from inside Mixin, by {@link MixinGate},
 * where an exception would stop every mod's mixins and not only this one's.
 */
public final class AdapterResolver {
	public static final String INDEX = "xelautototem.adapters.properties";
	/** What one adapter project says about itself; only read in a development run. */
	public static final String DEV_INDEX = "xelautototem.adapter.properties";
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
		private final List<String> mixins;
		private final String problem;

		private Resolution(String minecraft, String id, String entryClass, List<String> mixins, String problem) {
			this.minecraft = minecraft;
			this.id = id;
			this.entryClass = entryClass;
			this.mixins = Collections.unmodifiableList(mixins);
			this.problem = problem;
		}

		private static Resolution none(String minecraft, String problem) {
			return new Resolution(minecraft, null, null, Collections.emptyList(), problem);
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

		/**
		 * The mixin classes of this adapter, named relative to the package of the
		 * mod's one mixin config ({@code me.vexmc.xelautototem.mixin}). Empty when
		 * there is no adapter.
		 */
		public List<String> mixins() {
			return mixins;
		}

		/** Why no adapter applies, or null when one does. */
		public String problem() {
			return problem;
		}
	}

	public static synchronized Resolution resolve() {
		if (cached == null) {
			try {
				cached = compute();
			} catch (Throwable t) {
				cached = Resolution.none("unknown", "the adapter index could not be read (" + t + ")");
			}
		}
		return cached;
	}

	private static Resolution compute() throws IOException {
		String minecraft = minecraftVersion();
		if (Boolean.getBoolean(DISABLE_PROPERTY)) {
			return Resolution.none(minecraft, "switched off with -D" + DISABLE_PROPERTY + "=true");
		}
		Properties index = load(INDEX);

		if (index == null) {
			// Development run: the adapter of the project being run, not relocated.
			Properties dev = load(DEV_INDEX);
			List<String> mixins = dev == null ? Collections.emptyList() : names(dev.getProperty("mixins"), "");
			return new Resolution(minecraft, "dev", ADAPTER_PACKAGE + ".McEntry", mixins, null);
		}

		String id = System.getProperty(OVERRIDE_PROPERTY);
		if (id == null || id.isEmpty()) {
			id = lookup(index, minecraft);
		}
		if (id == null) {
			return Resolution.none(minecraft, "Minecraft " + minecraft + " is not in this build's support matrix ("
					+ index.getProperty("range", "unknown range") + ")");
		}
		if (index.getProperty("adapter." + id + ".built") == null) {
			return Resolution.none(minecraft, "Unknown adapter '" + id + "'");
		}
		// In the shipped jar every adapter's mixins sit in a package of their own.
		List<String> mixins = names(index.getProperty("adapter." + id + ".mixins"), id + ".");
		return new Resolution(minecraft, id, ADAPTER_PACKAGE + "." + id + ".McEntry", mixins, null);
	}

	private static List<String> names(String commaSeparated, String prefix) {
		List<String> names = new ArrayList<>();
		if (commaSeparated != null) {
			for (String name : commaSeparated.split(",")) {
				if (!name.trim().isEmpty()) {
					names.add(prefix + name.trim());
				}
			}
		}
		return names;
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

	private static Properties load(String resource) throws IOException {
		try (InputStream in = AdapterResolver.class.getClassLoader().getResourceAsStream(resource)) {
			if (in == null) {
				return null;
			}
			Properties properties = new Properties();
			properties.load(in);
			return properties;
		}
	}

	private static String minecraftVersion() {
		Optional<ModContainer> game = FabricLoader.getInstance().getModContainer("minecraft");
		return game.map(container -> container.getMetadata().getVersion().getFriendlyString()).orElse("unknown");
	}
}
