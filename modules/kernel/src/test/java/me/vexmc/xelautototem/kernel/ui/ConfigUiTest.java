package me.vexmc.xelautototem.kernel.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import me.vexmc.xelautototem.kernel.config.Options;
import me.vexmc.xelautototem.kernel.config.Preset;
import me.vexmc.xelautototem.kernel.config.Section;
import me.vexmc.xelautototem.kernel.config.Settings;
import me.vexmc.xelautototem.kernel.config.SettingsStore;
import me.vexmc.xelautototem.kernel.engine.TotemEngine;
import me.vexmc.xelautototem.kernel.port.Canvas;
import me.vexmc.xelautototem.kernel.port.GamePort.Item;
import me.vexmc.xelautototem.kernel.sim.FakeGame;
import me.vexmc.xelautototem.kernel.util.Rng;

/**
 * Drives the settings screen the way an adapter does, through a canvas that
 * records what was drawn. Text is measured at six pixels a character, as in
 * the game's default font.
 */
class ConfigUiTest {
	/** Records every draw call so a test can find where something ended up. */
	static final class RecordingCanvas implements Canvas {
		final int width;
		final int height;
		final List<Object[]> texts = new ArrayList<>();
		int fills;
		int clipDepth;

		RecordingCanvas(int width, int height) {
			this.width = width;
			this.height = height;
		}

		@Override
		public int width() {
			return width;
		}

		@Override
		public int height() {
			return height;
		}

		@Override
		public void fill(int x, int y, int w, int h, int argb) {
			fills++;
		}

		@Override
		public void text(String text, int x, int y, int argb, boolean shadow) {
			texts.add(new Object[] {text, x, y});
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
			clipDepth++;
		}

		@Override
		public void unclip() {
			clipDepth--;
			assertTrue(clipDepth >= 0, "unclip without clip");
		}

		int[] find(String text) {
			for (Object[] entry : texts) {
				if (entry[0].equals(text)) {
					return new int[] {(int) entry[1], (int) entry[2]};
				}
			}
			throw new AssertionError("'" + text + "' was not drawn. Drawn: " + drawn());
		}

		boolean has(String text) {
			return texts.stream().anyMatch(entry -> entry[0].equals(text));
		}

		List<String> drawn() {
			List<String> out = new ArrayList<>();
			for (Object[] entry : texts) {
				out.add((String) entry[0]);
			}
			return out;
		}
	}

	@TempDir
	Path dir;
	private SettingsStore store;
	private ConfigUi ui;
	private UiInput in;
	private int clicks;

	@BeforeEach
	void setUp() {
		store = new SettingsStore(dir.resolve("xelautototem.json"), line -> { });
		FakeGame game = new FakeGame();
		game.put(3, Item.TOTEM);
		TotemEngine engine = new TotemEngine(game, store::get, new Rng(1));
		ui = new ConfigUi(store, engine, "2.0.0", () -> clicks++);
		in = new UiInput();
	}

	private RecordingCanvas frame(int w, int h) {
		RecordingCanvas canvas = new RecordingCanvas(w, h);
		ui.render(canvas, in, 0);
		assertEquals(0, canvas.clipDepth, "every clip must be undone");
		return canvas;
	}

	private void clickAt(int x, int y, int w, int h) {
		in.mouseX = x;
		in.mouseY = y;
		in.pressed = true;
		in.down = true;
		frame(w, h);
		in.down = false;
		in.released = true;
		frame(w, h);
	}

	private void clickText(String text, int w, int h) {
		int[] at = frame(w, h).find(text);
		clickAt(at[0] + 2, at[1] + 3, w, h);
	}

	@Test
	void drawsAtEveryPlausibleWindowSizeOnEveryTab() {
		int[][] sizes = {{320, 240}, {427, 240}, {480, 270}, {640, 360}, {960, 540}, {1920, 1080}};
		for (int[] size : sizes) {
			for (Section section : Section.values()) {
				clickText(section.title(), size[0], size[1]);
				RecordingCanvas canvas = frame(size[0], size[1]);
				assertTrue(canvas.has("XelAutoTotem"));
				assertTrue(canvas.has("Done"));
				assertTrue(canvas.fills > 20);
			}
		}
	}

	@Test
	void everyOptionOfATabIsReachable() {
		for (Section section : Section.values()) {
			clickText(section.title(), 960, 540);
			RecordingCanvas canvas = frame(960, 540);
			Options.in(section).forEach(option -> assertTrue(canvas.has(option.label()),
					section + " should list '" + option.label() + "'"));
		}
	}

	@Test
	void clickingAToggleFlipsItAtOnce() {
		assertTrue(store.get().get(Options.ENABLED));
		int[] label = frame(960, 540).find("Enabled");
		// The switch is at the right end of the same row.
		int[] state = frame(960, 540).find("On");
		clickAt(state[0] + 20, label[1] + 2, 960, 540);
		assertFalse(store.get().get(Options.ENABLED));
		assertTrue(clicks > 0, "a click sound should play");
	}

	@Test
	void presetButtonsApplyAndReportThePreset() {
		clickText("Blatant", 960, 540);
		assertSame(Preset.BLATANT, Preset.of(store.get()));
		assertTrue(frame(960, 540).has("Preset"));

		store.set(store.get().with(Options.MOUSE_SPEED, 135));
		assertTrue(frame(960, 540).has("Custom"));

		clickText("Legit", 960, 540);
		assertSame(Preset.LEGIT, Preset.of(store.get()));
	}

	@Test
	void draggingASliderChangesItsValueAndReleasingLetsGo() {
		clickText("Mouse", 960, 540);
		RecordingCanvas canvas = frame(960, 540);
		int[] label = canvas.find("Speed");
		int[] value = canvas.find("100%");
		int before = store.get().get(Options.MOUSE_SPEED);

		// Press on the track a little left of the value text, then drag left.
		in.mouseX = value[0] - 40;
		in.mouseY = label[1] + 2;
		in.pressed = true;
		in.down = true;
		frame(960, 540);
		in.mouseX -= 30;
		frame(960, 540);
		int during = store.get().get(Options.MOUSE_SPEED);
		assertNotEquals(before, during);

		in.down = false;
		in.released = true;
		frame(960, 540);
		in.mouseX += 200;
		frame(960, 540);
		assertEquals(during, store.get().get(Options.MOUSE_SPEED), "moving after release must not drag");
	}

	@Test
	void resetTabOnlyResetsThatTab() {
		store.set(store.get().with(Options.MOUSE_SPEED, 250).with(Options.HUD_LOW, 9));
		clickText("Mouse", 960, 540);
		clickText("Reset tab", 960, 540);
		assertEquals(100, store.get().get(Options.MOUSE_SPEED));
		assertEquals(9, store.get().get(Options.HUD_LOW));

		clickText("Reset all", 960, 540);
		assertEquals(Settings.defaults(), store.get());
	}

	@Test
	void doneAsksToCloseAndClosingSaves() throws Exception {
		assertFalse(ui.closeRequested());
		store.set(store.get().with(Options.RETRIES, 7));
		clickText("Done", 960, 540);
		assertTrue(ui.closeRequested());
		ui.closed();

		SettingsStore reopened = new SettingsStore(dir.resolve("xelautototem.json"), line -> { });
		reopened.load();
		assertEquals(7, reopened.get().get(Options.RETRIES));
	}

	@Test
	void scrollingBringsLowerOptionsIntoViewOnASmallWindow() {
		clickText("Triggers", 320, 240);
		in.mouseX = 100;
		in.mouseY = 120;
		in.scroll = -8;
		RecordingCanvas after = frame(320, 240);
		int[] last = after.find(Options.RESTORE_CALM.label());
		assertTrue(last[1] < 240 - 22, "the last option should be above the footer after scrolling, at y=" + last[1]);
	}

	@Test
	void hoveringAnOptionExplainsIt() {
		int[] label = frame(960, 540).find(Options.HOTBAR_FIRST.label());
		in.mouseX = label[0] + 4;
		in.mouseY = label[1] + 2;
		RecordingCanvas canvas = frame(960, 540);
		String firstWords = Options.HOTBAR_FIRST.description().substring(0, 12);
		assertTrue(canvas.drawn().stream().anyMatch(line -> line.startsWith(firstWords)),
				"the description should appear in the side pane");
	}

	@Test
	void wrapKeepsEveryWordAndRespectsTheWidth() {
		RecordingCanvas canvas = new RecordingCanvas(100, 100);
		String text = "Moves spare totems from the inventory onto the hotbar so the next one is a key press away.";
		List<String> lines = PlainUi.wrap(canvas, text, 120);
		assertEquals(text, String.join(" ", lines));
		lines.forEach(line -> assertTrue(canvas.textWidth(line) <= 120, line));
	}

	@Test
	void hudDrawsACounterAndHidesWhenDisabled() {
		FakeGame game = new FakeGame();
		game.put(3, Item.TOTEM).put(20, Item.TOTEM);
		TotemEngine engine = new TotemEngine(game, store::get, new Rng(1));
		store.set(store.get().with(Options.HOTBAR_FIRST, false).with(Options.INVENTORY_METHOD,
				me.vexmc.xelautototem.kernel.config.Choices.InventoryMethod.NONE));
		engine.onTick();

		RecordingCanvas shown = new RecordingCanvas(640, 360);
		Hud.render(shown, engine, store.get());
		assertTrue(shown.has("2"), shown.drawn().toString());
		assertTrue(shown.fills > 10, "the totem glyph is drawn with fills");

		RecordingCanvas hidden = new RecordingCanvas(640, 360);
		Hud.render(hidden, engine, store.get().with(Options.HUD, false));
		assertTrue(hidden.texts.isEmpty());
		assertEquals(0, hidden.fills);
	}
}
