package me.vexmc.xelautototem.kernel.ui;

import java.util.function.Consumer;

import me.vexmc.xelautototem.kernel.config.Options;
import me.vexmc.xelautototem.kernel.config.Section;
import me.vexmc.xelautototem.kernel.config.SettingsStore;
import me.vexmc.xelautototem.kernel.engine.TotemEngine;
import me.vexmc.xelautototem.kernel.port.Canvas;
import me.vexmc.xelautototem.kernel.ui.card.CardUi;

/**
 * The settings screen.
 *
 * It is drawn and handled here, in the kernel, through {@link Canvas} and
 * {@link UiInput}. An adapter only supplies a blank screen that forwards
 * drawing and input, so the screen is the same on every Minecraft version and
 * a new option shows up in it by being added to {@link Options}.
 *
 * There are two renditions. {@link CardUi} paints the whole screen itself,
 * with rounded cards, gradients, smooth text and animation, and gives the
 * game one picture to show. {@link PlainUi} draws with flat rectangles and
 * the game's font. The painted one is used wherever it can run; if the canvas
 * cannot show pictures, or the painter fails for any reason, the plain one
 * takes over for the rest of the session, so the player is never left without
 * a way to change settings.
 *
 * Changes take effect at once, so their result can be watched in the preview
 * and in game, and are written to disk when the screen closes.
 */
public final class ConfigUi {
	/** What both renditions can do. */
	public interface Screen {
		void render(Canvas canvas, UiInput input, double nowMs);

		void selectTab(Section section);

		Section tab();

		/** Where the middle of the Done button was in the last frame drawn, in GUI-scaled pixels. */
		int doneButtonX();

		int doneButtonY();

		boolean closeRequested();
	}

	/** Set once the painted screen has failed; it is not tried again until the game restarts. */
	private static boolean paintedBroken;

	private final SettingsStore store;
	private final TotemEngine engine;
	private final String version;
	private final Runnable click;
	private final Consumer<String> log;

	private Screen screen;
	private Section tab = Section.GENERAL;
	private int frames;

	/**
	 * @param version shown beside the name
	 * @param click   plays the interface click sound
	 * @param log     receives a line if the painted screen has to be given up
	 */
	public ConfigUi(SettingsStore store, TotemEngine engine, String version, Runnable click, Consumer<String> log) {
		this.store = store;
		this.engine = engine;
		this.version = version;
		this.click = click;
		this.log = log;
	}

	public ConfigUi(SettingsStore store, TotemEngine engine, String version, Runnable click) {
		this(store, engine, version, click, line -> { });
	}

	/** Switches to a tab, as clicking it would. */
	public void selectTab(Section section) {
		tab = section;
		if (screen != null) {
			screen.selectTab(section);
		}
	}

	/** The tab on show. */
	public Section tab() {
		return screen == null ? tab : screen.tab();
	}

	/** Lets the painted screen be tried again. For tests, which share one JVM. */
	static void forgetFailure() {
		paintedBroken = false;
	}

	/** How many frames this screen has drawn. */
	public int framesDrawn() {
		return frames;
	}

	/** Where the middle of the Done button was in the last frame drawn, in GUI-scaled pixels. */
	public int doneButtonX() {
		return screen == null ? 0 : screen.doneButtonX();
	}

	public int doneButtonY() {
		return screen == null ? 0 : screen.doneButtonY();
	}

	/** True once the player has pressed Done. The adapter then closes its screen. */
	public boolean closeRequested() {
		return screen != null && screen.closeRequested();
	}

	/** True when the painted screen is the one on show. */
	public boolean painted() {
		return screen instanceof CardUi;
	}

	/** The painted screen's time accounting (see {@link CardUi#costs()}), or null when it is not on show. */
	public long[] paintCosts() {
		return screen instanceof CardUi ? ((CardUi) screen).costs() : null;
	}

	/** Call when the screen goes away, however that happened. */
	public void closed() {
		store.save();
	}

	public void render(Canvas canvas, UiInput input, double nowMs) {
		if (screen == null) {
			screen = choose(canvas);
			screen.selectTab(tab);
		}
		if (screen instanceof CardUi) {
			try {
				screen.render(canvas, input, nowMs);
			} catch (RuntimeException | LinkageError e) {
				giveUpOnPainting(e);
				screen.render(canvas, input, nowMs);
			}
		} else {
			screen.render(canvas, input, nowMs);
		}
		frames++;
	}

	private Screen choose(Canvas canvas) {
		if (!paintedBroken && canvas.pixelWidth() > 0 && canvas.pixelHeight() > 0) {
			try {
				return new CardUi(store, engine, version, click);
			} catch (RuntimeException | LinkageError e) {
				giveUpOnPainting(e);
				return screen;
			}
		}
		return new PlainUi(store, engine, version, click);
	}

	private void giveUpOnPainting(Throwable cause) {
		paintedBroken = true;
		log.accept("the painted settings screen is unavailable (" + cause + "); showing the plain one");
		for (StackTraceElement element : cause.getStackTrace()) {
			log.accept("    at " + element);
			if (!element.getClassName().startsWith("me.vexmc")) {
				break;
			}
		}
		Section current = screen == null ? tab : screen.tab();
		screen = new PlainUi(store, engine, version, click);
		screen.selectTab(current);
	}
}
