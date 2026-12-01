package me.vexmc.xelautototem.kernel.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import me.vexmc.xelautototem.kernel.config.Choices.InventoryMethod;
import me.vexmc.xelautototem.kernel.config.Options;
import me.vexmc.xelautototem.kernel.config.Preset;
import me.vexmc.xelautototem.kernel.config.Section;
import me.vexmc.xelautototem.kernel.config.SettingsStore;
import me.vexmc.xelautototem.kernel.engine.TotemEngine;
import me.vexmc.xelautototem.kernel.port.Canvas;
import me.vexmc.xelautototem.kernel.port.GamePort.Item;
import me.vexmc.xelautototem.kernel.port.PixelImage;
import me.vexmc.xelautototem.kernel.sim.FakeGame;
import me.vexmc.xelautototem.kernel.util.Rng;

/**
 * Drives the painted settings screen the way an adapter does: a canvas that
 * can show a picture, and mouse and key events handed over once a frame.
 *
 * The game window here is 1280 by 720 real pixels at GUI scale 1. At that
 * size the window is drawn life size with its top-left corner at (120, 72),
 * so a position in the design's own coordinates is that far from the same
 * position on screen. The tests click where the design puts things.
 */
class CardUiTest {
	private static final int LEFT = 120;
	private static final int TOP = 72;

	/** Keeps the last picture it was given. */
	static final class PictureCanvas implements Canvas {
		final int pixelWidth;
		final int pixelHeight;
		final int guiScale;
		PixelImage picture;
		int pictureX;
		int pictureY;
		int pictures;
		boolean failNextPicture;

		PictureCanvas(int pixelWidth, int pixelHeight, int guiScale) {
			this.pixelWidth = pixelWidth;
			this.pixelHeight = pixelHeight;
			this.guiScale = guiScale;
		}

		@Override
		public int width() {
			return pixelWidth / guiScale;
		}

		@Override
		public int height() {
			return pixelHeight / guiScale;
		}

		@Override
		public void fill(int x, int y, int w, int h, int argb) {
		}

		@Override
		public void text(String text, int x, int y, int argb, boolean shadow) {
		}

		@Override
		public int textWidth(String text) {
			return text.length() * 6;
		}

		@Override
		public int lineHeight() {
			return 9;
		}

		@Override
		public void clip(int x, int y, int w, int h) {
		}

		@Override
		public void unclip() {
		}

		@Override
		public int pixelWidth() {
			return pixelWidth;
		}

		@Override
		public int pixelHeight() {
			return pixelHeight;
		}

		@Override
		public void image(PixelImage image, int pixelX, int pixelY) {
			if (failNextPicture) {
				failNextPicture = false;
				throw new IllegalStateException("no textures today");
			}
			picture = image;
			pictureX = pixelX;
			pictureY = pixelY;
			pictures++;
		}
	}

	@TempDir
	Path dir;
	private SettingsStore store;
	private ConfigUi ui;
	private UiInput in;
	private PictureCanvas canvas;
	private int clicks;
	private double clock = 1000;

	@BeforeEach
	void setUp() {
		ConfigUi.forgetFailure();
		store = new SettingsStore(dir.resolve("xelautototem.json"), line -> { });
		FakeGame game = new FakeGame();
		game.put(3, Item.TOTEM);
		TotemEngine engine = new TotemEngine(game, store::get, new Rng(1));
		ui = new ConfigUi(store, engine, "2.0.0", () -> clicks++);
		in = new UiInput();
		in.mouseX = -1;
		in.mouseY = -1;
		canvas = new PictureCanvas(1280, 720, 1);
		// Let the window finish opening, so it has stopped moving.
		frames(40);
	}

	@AfterEach
	void tearDown() {
		ConfigUi.forgetFailure();
	}

	private void frames(int count) {
		for (int i = 0; i < count; i++) {
			clock += 16.7;
			ui.render(canvas, in, clock);
		}
	}

	/** Puts the mouse on a point given in the design's coordinates. */
	private void moveTo(double x, double y) {
		in.mouseX = (int) Math.floor(LEFT + x);
		in.mouseY = (int) Math.floor(TOP + y);
		frames(1);
	}

	private void clickAt(double x, double y) {
		moveTo(x, y);
		in.pressed = true;
		in.down = true;
		frames(1);
		in.down = false;
		in.released = true;
		frames(1);
	}

	private void open(Section section) {
		ui.selectTab(section);
		frames(30);
	}

	private void key(int key) {
		in.key = key;
		frames(1);
	}

	private void type(String digits) {
		in.digits = digits;
		frames(1);
	}

	// Where the design puts things on the Timing page.
	private static final double STEP_PLUS_X = 657;
	private static final double STEP_MINUS_X = 569;
	private static final double STEP_NUMBER_X = 613;

	private static double stepY(int index) {
		return 124 + 75.6 * index + 37.8;
	}

	@Test
	void theGameIsHandedOnePictureOfTheWindowAndItsShadow() {
		assertTrue(ui.painted());
		assertNotNull(canvas.picture);
		assertEquals(1040 + 2 * 72, canvas.picture.width());
		assertEquals(576 + 2 * 72, canvas.picture.height());
		assertEquals((1280 - canvas.picture.width()) / 2, canvas.pictureX, "centred");
		int[] pixels = canvas.picture.pixels();
		int centre = pixels[(72 + 288) * canvas.picture.width() + 72 + 520];
		assertEquals(0xFF, centre >>> 24, "the middle of the window is solid");
		assertEquals(0, pixels[0] >>> 24 & 0xF0, "the far corner is all but clear: only the shadow's last trace");
	}

	@Test
	void everySectionPaintsAtEveryPlausibleWindowSize() {
		int[][] windows = {{640, 360, 1}, {854, 480, 2}, {1280, 720, 2}, {1920, 1080, 3}, {2560, 1440, 4}, {3840, 2160, 4}};
		for (int[] window : windows) {
			canvas = new PictureCanvas(window[0], window[1], window[2]);
			for (Section section : Section.values()) {
				ui.selectTab(section);
				frames(3);
				assertTrue(ui.painted(), section + " at " + window[0] + "x" + window[1]);
				assertTrue(canvas.picture.width() <= window[0] + 2 * 72 * 4, "picture is about the size of the window");
			}
		}
	}

	@Test
	void plusAndMinusStepADelay() {
		open(Section.TIMING);
		int before = store.get().get(Options.REACTION);
		clickAt(STEP_PLUS_X, stepY(0));
		assertEquals(before + 5, store.get().get(Options.REACTION));
		clickAt(STEP_MINUS_X, stepY(0));
		clickAt(STEP_MINUS_X, stepY(0));
		assertEquals(before - 5, store.get().get(Options.REACTION));
		assertEquals(Options.KEY_GAP.fallback(), store.get().get(Options.KEY_GAP), "the next step is untouched");

		clickAt(STEP_PLUS_X, stepY(3));
		assertEquals(Options.DWELL.fallback() + 5, store.get().get(Options.DWELL), "each row has its own stepper");
		assertTrue(clicks >= 4, "every press clicks");
	}

	@Test
	void holdingPlusKeepsStepping() {
		open(Section.TIMING);
		int before = store.get().get(Options.CLOSE);
		moveTo(STEP_PLUS_X, stepY(4));
		in.pressed = true;
		in.down = true;
		frames(60);
		in.down = false;
		in.released = true;
		frames(1);
		int after = store.get().get(Options.CLOSE);
		assertTrue(after >= before + 30, "a second of holding should have stepped many times, got " + (after - before));
		frames(30);
		assertEquals(after, store.get().get(Options.CLOSE), "letting go stops it");
	}

	@Test
	void typingReplacesTheNumber() {
		open(Section.TIMING);
		clickAt(STEP_NUMBER_X, stepY(0));
		assertTrue(in.capturesKeys, "an edit in progress keeps Escape from closing the screen");
		type("2");
		type("5");
		type("0");
		assertEquals(Options.REACTION.fallback(), store.get().get(Options.REACTION), "nothing changes until the edit ends");
		key(UiInput.KEY_ENTER);
		assertEquals(250, store.get().get(Options.REACTION));
		assertFalse(in.capturesKeys);
	}

	@Test
	void escapeAbandonsATypedNumber() {
		open(Section.TIMING);
		clickAt(STEP_NUMBER_X, stepY(1));
		type("9");
		key(UiInput.KEY_ESCAPE);
		assertEquals(Options.KEY_GAP.fallback(), store.get().get(Options.KEY_GAP));
		assertFalse(in.capturesKeys);
	}

	@Test
	void clickingAwayKeepsATypedNumber() {
		open(Section.TIMING);
		clickAt(STEP_NUMBER_X, stepY(2));
		type("4");
		type("0");
		// Somewhere on the page with nothing under it.
		clickAt(500, 50);
		assertEquals(40, store.get().get(Options.INVENTORY_OPEN));
	}

	@Test
	void backspaceRemovesTheLastDigit() {
		open(Section.TIMING);
		clickAt(STEP_NUMBER_X, stepY(0));
		type("3");
		type("0");
		type("0");
		key(UiInput.KEY_BACKSPACE);
		key(UiInput.KEY_ENTER);
		assertEquals(30, store.get().get(Options.REACTION));
	}

	@Test
	void aTypedNumberIsBroughtWithinLimits() {
		open(Section.TIMING);
		clickAt(STEP_NUMBER_X, stepY(0));
		type("99999");
		key(UiInput.KEY_ENTER);
		assertEquals(Options.REACTION.max(), store.get().get(Options.REACTION));
	}

	@Test
	void theWheelNudgesTheNumberUnderIt() {
		open(Section.TIMING);
		moveTo(STEP_NUMBER_X, stepY(3));
		in.scroll = 1;
		frames(1);
		assertEquals(Options.DWELL.fallback() + 5, store.get().get(Options.DWELL));
		in.scroll = -1;
		frames(1);
		in.scroll = -1;
		frames(1);
		assertEquals(Options.DWELL.fallback() - 5, store.get().get(Options.DWELL));
	}

	@Test
	void aPresetIsOneClick() {
		assertSame(Preset.LEGIT, Preset.of(store.get()));
		// The last button of the row, a little in from its right edge.
		clickAt(1012 - 3 - 20, 29 + 17);
		assertSame(Preset.BLATANT, Preset.of(store.get()));
	}

	@Test
	void theRailSwitchesSections() {
		Section[] order = {Section.GENERAL, Section.TIMING, Section.MOUSE, Section.TRIGGERS, Section.HOTBAR, Section.HUD,
				Section.ADVANCED};
		for (int i = order.length - 1; i >= 0; i--) {
			clickAt(98, 84 + 39 * i + 18);
			assertSame(order[i], ui.tab());
		}
	}

	@Test
	void clickingASwitchRowFlipsIt() {
		open(Section.GENERAL);
		assertTrue(store.get().get(Options.ENABLED));
		// Anywhere along the first row of the first card, not only on the switch.
		clickAt(400, 122 + 21);
		assertFalse(store.get().get(Options.ENABLED));
		clickAt(672 - 19, 122 + 21);
		assertTrue(store.get().get(Options.ENABLED));
	}

	@Test
	void aListOpensAndPicks() {
		open(Section.GENERAL);
		assertSame(InventoryMethod.HOVER_SWAP, store.get().get(Options.INVENTORY_METHOD));
		double rowY = 122 + 2 * 42 + 21;
		clickAt(672 - 30, rowY);
		assertTrue(in.capturesKeys, "an open list is something Escape should close first");
		// The second entry of the list that opened under the box.
		clickAt(672 - 30, rowY - 15 + 34 + 4 + 30 + 15);
		assertSame(InventoryMethod.PICK_AND_PLACE, store.get().get(Options.INVENTORY_METHOD));
		assertFalse(in.capturesKeys, "picking closes the list");
	}

	@Test
	void aPressOutsideAnOpenListOnlyClosesIt() {
		open(Section.GENERAL);
		double rowY = 122 + 2 * 42 + 21;
		clickAt(672 - 30, rowY);
		// On the first row's switch, which must not flip from this press.
		clickAt(672 - 19, 122 + 21);
		assertTrue(store.get().get(Options.ENABLED));
		assertFalse(in.capturesKeys);
		assertSame(InventoryMethod.HOVER_SWAP, store.get().get(Options.INVENTORY_METHOD));
	}

	@Test
	void doneAsksToClose() {
		assertFalse(ui.closeRequested());
		// The button says where it is, in GUI units, as the adapter's test needs.
		in.mouseX = ui.doneButtonX();
		in.mouseY = ui.doneButtonY();
		in.pressed = true;
		in.down = true;
		frames(1);
		assertTrue(ui.closeRequested());
	}

	@Test
	void resetPutsTheSectionBack() {
		open(Section.TIMING);
		clickAt(STEP_PLUS_X, stepY(0));
		clickAt(STEP_PLUS_X, stepY(2));
		store.set(store.get().with(Options.HUD_LOW, 7));
		// "Reset timing" sits left of Done; a point well inside it.
		clickAt(ui.doneButtonX() - LEFT - 38 - 8 - 30, 522 + 16);
		assertEquals(Options.REACTION.fallback(), store.get().get(Options.REACTION));
		assertEquals(Options.INVENTORY_OPEN.fallback(), store.get().get(Options.INVENTORY_OPEN));
		assertEquals(7, store.get().get(Options.HUD_LOW), "other sections are left alone");
	}

	@Test
	void nothingIsRepaintedForAFrameThatFollowsTooSoon() {
		long revision = canvas.picture.revision();
		int shown = canvas.pictures;
		// Two milliseconds on, with nothing pressed: the same picture is shown again.
		clock += 2;
		ui.render(canvas, in, clock);
		assertEquals(revision, canvas.picture.revision(), "not repainted");
		assertEquals(shown + 1, canvas.pictures, "but still shown");
		frames(1);
		assertTrue(canvas.picture.revision() > revision, "an ordinary frame paints again");
	}

	@Test
	void thePlainScreenTakesOverIfPaintingFails() {
		canvas.failNextPicture = true;
		frames(1);
		assertFalse(ui.painted(), "the plain screen is on show");
		frames(5);
		assertFalse(ui.closeRequested());

		// And it is not tried again for a screen opened later in the session.
		ConfigUi later = new ConfigUi(store, new TotemEngine(new FakeGame(), store::get, new Rng(2)), "2.0.0", () -> { });
		later.render(canvas, new UiInput(), clock + 100);
		assertFalse(later.painted());
	}
}
