package me.vexmc.xelautototem.kernel;

import java.nio.file.Path;
import java.util.function.Consumer;

import me.vexmc.xelautototem.kernel.config.Options;
import me.vexmc.xelautototem.kernel.config.Settings;
import me.vexmc.xelautototem.kernel.config.SettingsStore;
import me.vexmc.xelautototem.kernel.engine.TotemEngine;
import me.vexmc.xelautototem.kernel.port.Canvas;
import me.vexmc.xelautototem.kernel.port.GamePort;
import me.vexmc.xelautototem.kernel.port.GamePort.Cue;
import me.vexmc.xelautototem.kernel.ui.ConfigUi;
import me.vexmc.xelautototem.kernel.ui.Hud;
import me.vexmc.xelautototem.kernel.util.Rng;

/**
 * The whole mod, minus Minecraft.
 *
 * An adapter builds one of these with its {@link GamePort} and then only
 * forwards the handful of things the game tells it: a tick passed, a frame is
 * about to be drawn, a totem popped, a key was pressed, the HUD or the
 * settings screen needs drawing. Everything the mod decides is decided behind
 * this class.
 */
public final class XatCore {
	private final GamePort game;
	private final SettingsStore store;
	private final TotemEngine engine;
	private final UpdateCheck updates;
	private final String version;
	private final Consumer<String> log;
	private boolean updateAnnounced;
	private boolean wasInWorld;
	private int hudFrames;
	private int failures;

	/**
	 * @param game       the adapter's view of the running game
	 * @param configFile where settings are kept
	 * @param version    this mod's version, for display and the update check
	 * @param log        receives log lines, without any prefix
	 */
	public XatCore(GamePort game, Path configFile, String version, Consumer<String> log) {
		this.game = game;
		this.version = version;
		this.log = log;
		this.store = new SettingsStore(configFile, log);
		this.store.load();
		this.engine = new TotemEngine(game, store::get, Rng.seededFromClock());
		this.updates = new UpdateCheck(version);
		if (store.get().get(Options.UPDATE_CHECK)) {
			try {
				updates.start(log);
			} catch (LinkageError e) {
				// A trimmed-down Java runtime may ship without the HTTP client.
				log.accept("update check unavailable on this Java runtime");
			}
		}
	}

	// ---- from the game -----------------------------------------------------------

	/** Once per client tick. */
	public void onTick() {
		try {
			engine.onTick();
			announceUpdateOnce();
		} catch (RuntimeException e) {
			fail("tick", e);
		}
	}

	/** Once per rendered frame, before the game handles that frame. */
	public void onFrame() {
		try {
			engine.onFrame();
		} catch (RuntimeException e) {
			fail("frame", e);
		}
	}

	/** The local player's totem just popped. */
	public void onPop() {
		try {
			engine.onPop();
		} catch (RuntimeException e) {
			// This is called from inside the game's packet handler.
			fail("pop", e);
		}
	}

	/** The toggle key was pressed. */
	public void toggle() {
		Settings settings = store.get();
		boolean enabled = !settings.get(Options.ENABLED);
		store.set(settings.with(Options.ENABLED, enabled));
		store.save();
		if (settings.get(Options.ANNOUNCE)) {
			game.actionBar("XelAutoTotem " + (enabled ? "on" : "off"));
		}
	}

	/** Draws the overlay. Call from the game's HUD pass. */
	public void renderHud(Canvas canvas) {
		try {
			Hud.render(canvas, engine, store.get());
			hudFrames++;
		} catch (RuntimeException e) {
			fail("hud", e);
		}
	}

	/** A fresh settings screen. Call {@link ConfigUi#closed()} when the adapter's screen goes away. */
	public ConfigUi openConfig() {
		return new ConfigUi(store, engine, version, () -> game.play(Cue.CLICK), log);
	}

	// ---- for adapters and tests -----------------------------------------------------

	public SettingsStore settings() {
		return store;
	}

	public TotemEngine engine() {
		return engine;
	}

	public String version() {
		return version;
	}

	/** How many times the overlay has been drawn. */
	public int hudFrames() {
		return hudFrames;
	}

	/** How many internal errors have been caught and logged. Zero in a healthy session. */
	public int failures() {
		return failures;
	}

	// ---- internals -------------------------------------------------------------------

	private void announceUpdateOnce() {
		boolean inWorld = game.inWorld();
		if (inWorld && !wasInWorld && !updateAnnounced && updates.newerVersion() != null
				&& store.get().get(Options.UPDATE_CHECK)) {
			updateAnnounced = true;
			game.chat("XelAutoTotem " + updates.newerVersion() + " is available (you have " + version + "): "
					+ UpdateCheck.RELEASES_PAGE);
		}
		wasInWorld = inWorld;
	}

	/**
	 * A bug in the mod must never take the game down with it. The first few
	 * failures are logged; after that the mod switches itself off for the
	 * session so a persistent fault cannot spam the log every frame.
	 */
	private void fail(String where, RuntimeException e) {
		failures++;
		if (failures <= 3) {
			log.accept("error in " + where + ": " + e);
			for (StackTraceElement element : e.getStackTrace()) {
				log.accept("    at " + element);
				if (!element.getClassName().startsWith("me.vexmc")) {
					break;
				}
			}
		}
		if (failures == 3) {
			log.accept("too many errors; disabling for this session");
			store.set(store.get().with(Options.ENABLED, false));
		}
	}
}
