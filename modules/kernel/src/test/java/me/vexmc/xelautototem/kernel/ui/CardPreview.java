package me.vexmc.xelautototem.kernel.ui;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import me.vexmc.xelautototem.kernel.config.Options;
import me.vexmc.xelautototem.kernel.config.Preset;
import me.vexmc.xelautototem.kernel.config.Section;
import me.vexmc.xelautototem.kernel.config.Settings;
import me.vexmc.xelautototem.kernel.config.SettingsStore;
import me.vexmc.xelautototem.kernel.engine.TotemEngine;
import me.vexmc.xelautototem.kernel.port.Canvas;
import me.vexmc.xelautototem.kernel.port.GamePort.Item;
import me.vexmc.xelautototem.kernel.port.PixelImage;
import me.vexmc.xelautototem.kernel.sim.FakeGame;
import me.vexmc.xelautototem.kernel.util.Rng;

/**
 * Draws the painted settings screen to PNG files without starting the game.
 *
 * The screen paints itself into a picture and asks the canvas only to show
 * it, so a canvas that keeps the picture is enough to see exactly what the
 * game would show, pixel for pixel, font included.
 *
 * <pre>./gradlew :kernel:cardPreview</pre>
 *
 * writes to {@code modules/kernel/build/card-preview}. It also prints how long
 * a frame takes to paint, since the painting runs once per frame in game.
 */
public final class CardPreview {
	private CardPreview() {
	}

	/** A canvas that shows pictures by copying them onto an image of the game window. */
	static final class WindowCanvas implements Canvas {
		private final int pixelWidth;
		private final int pixelHeight;
		private final int guiScale;
		final BufferedImage image;
		private final Graphics2D g;
		/** Whether pictures are actually laid onto the image. Off while only timing the painting. */
		private final boolean keep;

		WindowCanvas(int pixelWidth, int pixelHeight, int guiScale, boolean keep) {
			this.pixelWidth = pixelWidth;
			this.pixelHeight = pixelHeight;
			this.guiScale = guiScale;
			this.keep = keep;
			this.image = new BufferedImage(keep ? pixelWidth : 1, keep ? pixelHeight : 1, BufferedImage.TYPE_INT_ARGB);
			this.g = image.createGraphics();
			// Something game-like behind the window, so the dimming is visible.
			for (int y = 0; keep && y < pixelHeight; y += 64) {
				for (int x = 0; x < pixelWidth; x += 64) {
					boolean sky = y < pixelHeight * 0.45;
					boolean even = ((x + y) / 64) % 2 == 0;
					g.setColor(sky ? (even ? new Color(0x7FA8D8) : new Color(0x86AEDC))
							: (even ? new Color(0x5B8C3A) : new Color(0x6FA046)));
					g.fillRect(x, y, 64, 64);
				}
			}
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
			if (!keep) {
				return;
			}
			g.setColor(new Color(argb, true));
			g.fillRect(x * guiScale, y * guiScale, w * guiScale, h * guiScale);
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
		public void image(PixelImage picture, int pixelX, int pixelY) {
			if (!keep) {
				return;
			}
			// The picture is 0xAABBGGRR with straight alpha; turn it back into the
			// ARGB an image wants and lay it over the window.
			int w = picture.width();
			int h = picture.height();
			int[] abgr = picture.pixels();
			BufferedImage layer = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
			int[] argb = new int[w * h];
			for (int i = 0; i < argb.length; i++) {
				int p = abgr[i];
				argb[i] = (p & 0xFF00FF00) | ((p & 0xFF) << 16) | ((p >> 16) & 0xFF);
			}
			layer.setRGB(0, 0, w, h, argb, 0, w);
			g.drawImage(layer, pixelX, pixelY, null);
		}
	}

	public static void main(String[] args) throws IOException {
		Path out = new File(args.length > 0 ? args[0] : "build/card-preview").toPath();
		Files.createDirectories(out);
		Path scratch = Files.createTempDirectory("xat-card-preview");
		SettingsStore store = new SettingsStore(scratch.resolve("settings.json"), line -> { });

		FakeGame game = new FakeGame();
		game.put(40, Item.TOTEM).put(3, Item.TOTEM).put(20, Item.TOTEM).put(21, Item.TOTEM);
		TotemEngine engine = new TotemEngine(game, store::get, new Rng(4));
		engine.onTick();

		// Every section as the game shows it in a 1280 by 720 window.
		for (Section section : Section.values()) {
			shot(store, engine, section, 1280, 720, 2, -1, -1, out.resolve(section.id() + ".png"));
		}
		// The mouse resting on a delay, and on a row of another page.
		shot(store, engine, Section.TIMING, 1280, 720, 2, 245, 114, out.resolve("timing-hover.png"));
		shot(store, engine, Section.GENERAL, 1280, 720, 2, 230, 150, out.resolve("general-hover.png"));
		// A full-HD window and the small default one.
		shot(store, engine, Section.TIMING, 1920, 1080, 3, -1, -1, out.resolve("timing-1080.png"));
		shot(store, engine, Section.MOUSE, 854, 480, 2, -1, -1, out.resolve("mouse-480.png"));
		// Large monitors, mostly to see what a frame costs there.
		shot(store, engine, Section.TIMING, 2560, 1440, 4, -1, -1, out.resolve("timing-1440.png"));
		shot(store, engine, Section.TIMING, 3840, 2160, 4, -1, -1, out.resolve("timing-2160.png"));
		// Settings that are no preset, and the one that uses no cursor.
		store.set(store.get().with(Options.REACTION, 220).with(Options.HUD_LOW, 4));
		shot(store, engine, Section.TIMING, 1280, 720, 2, -1, -1, out.resolve("timing-custom.png"));
		store.set(Preset.BLATANT.apply(Settings.defaults()));
		shot(store, engine, Section.TIMING, 1280, 720, 2, -1, -1, out.resolve("timing-blatant.png"));
		store.set(Settings.defaults());

		System.out.println("wrote previews to " + out.toAbsolutePath());
	}

	private static void shot(SettingsStore store, TotemEngine engine, Section section, int pixelWidth, int pixelHeight,
			int guiScale, int mouseX, int mouseY, Path file) throws IOException {
		ConfigUi ui = new ConfigUi(store, engine, "2.0.0", () -> { }, System.out::println);
		ui.selectTab(section);
		UiInput input = new UiInput();
		input.mouseX = mouseX;
		input.mouseY = mouseY;
		WindowCanvas canvas = null;
		// Let the opening animation, the hover fades and the preview run for a
		// second and a half of pretend time at 60 frames a second.
		int frames = 90;
		long painting = 0;
		for (int frame = 0; frame < frames; frame++) {
			canvas = new WindowCanvas(pixelWidth, pixelHeight, guiScale, frame == frames - 1);
			long before = System.nanoTime();
			ui.render(canvas, input, 1000 + frame * 16.7);
			if (frame >= frames / 2 && frame < frames - 1) {
				painting += System.nanoTime() - before;
			}
		}
		ImageIO.write(canvas.image, "png", file.toFile());
		long[] costs = ui.paintCosts();
		String split = costs == null ? "" : String.format("  (backdrop %.2f, drawing %.2f, copying out %.2f over all frames)",
				costs[0] / 1e6 / costs[3], costs[1] / 1e6 / costs[3], costs[2] / 1e6 / costs[3]);
		System.out.printf("%-22s %4dx%-4d painted=%s  %.2f ms a frame%s%n", file.getFileName(), pixelWidth, pixelHeight,
				ui.painted(), painting / 1e6 / (frames - 1 - frames / 2), split);
	}
}
