package me.vexmc.xelautototem.kernel.ui;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import javax.imageio.ImageIO;

import me.vexmc.xelautototem.kernel.config.Choices.MouseStyle;
import me.vexmc.xelautototem.kernel.config.Options;
import me.vexmc.xelautototem.kernel.config.Preset;
import me.vexmc.xelautototem.kernel.config.Section;
import me.vexmc.xelautototem.kernel.config.Settings;
import me.vexmc.xelautototem.kernel.config.SettingsStore;
import me.vexmc.xelautototem.kernel.engine.TotemEngine;
import me.vexmc.xelautototem.kernel.mouse.MousePath;
import me.vexmc.xelautototem.kernel.mouse.MousePlanner;
import me.vexmc.xelautototem.kernel.mouse.MouseProfile;
import me.vexmc.xelautototem.kernel.port.Canvas;
import me.vexmc.xelautototem.kernel.port.GamePort.Item;
import me.vexmc.xelautototem.kernel.sim.FakeGame;
import me.vexmc.xelautototem.kernel.util.Rect;
import me.vexmc.xelautototem.kernel.util.Rng;
import me.vexmc.xelautototem.kernel.util.Vec2;

/**
 * Draws the mod's interface to PNG files without starting the game.
 *
 * The settings screen and the HUD are drawn by the kernel through
 * {@link Canvas}, so a canvas backed by an image is all it takes to look at
 * them. This is a development aid for layout work: run it, open the images.
 * The font is not Minecraft's, so text is a little different in width, but
 * every size and position is the real one.
 *
 * <pre>./gradlew :kernel:uiPreview</pre>
 *
 * writes to {@code modules/kernel/build/ui-preview}.
 */
public final class UiPreview {
	/** Pixels per GUI unit in the written images. */
	private static final int ZOOM = 2;

	private UiPreview() {
	}

	/** A {@link Canvas} over a BufferedImage. */
	static final class ImageCanvas implements Canvas {
		private final int width;
		private final int height;
		final BufferedImage image;
		private final Graphics2D g;
		private final FontMetrics metrics;
		private final Deque<Shape> clips = new ArrayDeque<>();

		ImageCanvas(int width, int height) {
			this.width = width;
			this.height = height;
			this.image = new BufferedImage(width * ZOOM, height * ZOOM, BufferedImage.TYPE_INT_ARGB);
			this.g = image.createGraphics();
			g.scale(ZOOM, ZOOM);
			g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
			g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 8));
			this.metrics = g.getFontMetrics();
			// Something game-like behind the interface, so translucency is visible.
			for (int y = 0; y < height; y += 16) {
				for (int x = 0; x < width; x += 16) {
					g.setColor(((x + y) / 16) % 2 == 0 ? new Color(0x5B8C3A) : new Color(0x6FA046));
					g.fillRect(x, y, 16, 16);
				}
			}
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
			if (w > 0 && h > 0) {
				g.setColor(new Color(argb, true));
				g.fillRect(x, y, w, h);
			}
		}

		@Override
		public void text(String text, int x, int y, int argb, boolean shadow) {
			if (shadow) {
				g.setColor(new Color(0x3F000000 | (argb & 0xFF000000), true));
				g.drawString(text, x + 1, y + 8);
			}
			g.setColor(new Color(argb, true));
			g.drawString(text, x, y + 7);
		}

		@Override
		public int textWidth(String text) {
			return metrics.stringWidth(text);
		}

		@Override
		public int lineHeight() {
			return 9;
		}

		@Override
		public void clip(int x, int y, int w, int h) {
			clips.push(g.getClip() == null ? new java.awt.Rectangle(0, 0, width, height) : g.getClip());
			g.clipRect(x, y, w, h);
		}

		@Override
		public void unclip() {
			g.setClip(clips.pop());
		}

		void save(Path file) throws IOException {
			Files.createDirectories(file.getParent());
			ImageIO.write(image, "png", file.toFile());
		}
	}

	public static void main(String[] args) throws IOException {
		Path out = new File(args.length > 0 ? args[0] : "build/ui-preview").toPath();
		Path scratch = Files.createTempDirectory("xat-preview");
		SettingsStore store = new SettingsStore(scratch.resolve("settings.json"), line -> { });

		FakeGame game = new FakeGame();
		game.put(40, Item.TOTEM).put(3, Item.TOTEM).put(20, Item.TOTEM).put(21, Item.TOTEM);
		TotemEngine engine = new TotemEngine(game, store::get, new Rng(4));
		engine.onTick();

		// Every tab at a common size, and the first tab at the smallest and a large one.
		for (Section section : Section.values()) {
			renderScreen(store, engine, section, 480, 270, -1, -1,
					out.resolve("settings-" + section.id() + ".png"));
		}
		renderScreen(store, engine, Section.GENERAL, 320, 240, -1, -1, out.resolve("settings-small.png"));
		renderScreen(store, engine, Section.TIMING, 640, 360, 200, 150, out.resolve("settings-hover.png"));
		store.set(Preset.BLATANT.apply(store.get()));
		renderScreen(store, engine, Section.MOUSE, 480, 270, -1, -1, out.resolve("settings-mouse-blatant.png"));
		store.set(Settings.defaults());

		// The HUD at each anchor, on one image.
		ImageCanvas hud = new ImageCanvas(480, 270);
		hud.fill(480 / 2 - 91, 270 - 22, 182, 22, 0xC0101010);
		hud.fill(480 / 2 - 91 - 29, 270 - 23, 24, 24, 0xC0101010);
		for (me.vexmc.xelautototem.kernel.config.Choices.HudAnchor anchor
				: me.vexmc.xelautototem.kernel.config.Choices.HudAnchor.values()) {
			Hud.render(hud, engine, store.get().with(Options.HUD_ANCHOR, anchor).with(Options.DEBUG, false));
		}
		hud.save(out.resolve("hud-anchors.png"));

		paths(out.resolve("mouse-paths.png"));
		System.out.println("wrote previews to " + out.toAbsolutePath());
	}

	private static void renderScreen(SettingsStore store, TotemEngine engine, Section section, int w, int h, int mouseX,
			int mouseY, Path file) throws IOException {
		ConfigUi ui = new ConfigUi(store, engine, "2.0.0", () -> { });
		ui.selectTab(section);
		UiInput input = new UiInput();
		input.mouseX = mouseX;
		input.mouseY = mouseY;
		ImageCanvas canvas = new ImageCanvas(w, h);
		// The preview animates; let it run for a moment so its trail is visible.
		for (int frame = 0; frame < 40; frame++) {
			canvas = new ImageCanvas(w, h);
			ui.render(canvas, input, frame * 7.0);
		}
		canvas.save(file);
	}

	/**
	 * Forty planned movements from the middle of a 1280 by 720 window to slots
	 * of a real inventory layout, for each style: what the planner draws.
	 */
	private static void paths(Path file) throws IOException {
		int w = 1280;
		int h = 720;
		BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setColor(new Color(0x15181B));
		g.fillRect(0, 0, w, h);
		FakeGame layout = new FakeGame();
		layout.screen = me.vexmc.xelautototem.kernel.port.GamePort.Screen.INVENTORY;
		List<me.vexmc.xelautototem.kernel.port.SlotBox> slots = layout.slots();
		g.setColor(new Color(0x2A3036));
		for (me.vexmc.xelautototem.kernel.port.SlotBox box : slots) {
			Rect r = box.bounds();
			g.fillRect((int) r.x(), (int) r.y(), (int) r.width(), (int) r.height());
		}
		Rng rng = new Rng(2);
		MouseProfile human = MouseProfile.from(Settings.defaults());
		Vec2 start = new Vec2(w / 2.0, h / 2.0);
		for (int i = 0; i < 40; i++) {
			Rect target = slots.get(rng.intBetween(0, slots.size() - 1)).bounds();
			MousePath path = MousePlanner.plan(start, target, human, rng.fork());
			// One dot per 4 ms: spacing shows speed.
			int steps = (int) Math.ceil(path.duration() / 4);
			for (int s = 0; s <= steps; s++) {
				Vec2 p = path.at(s * 4.0);
				g.setColor(new Color(0xE9, 0xC4, 0x6A, 150));
				g.fillRect((int) Math.round(p.x()), (int) Math.round(p.y()), 2, 2);
			}
			g.setColor(new Color(0x5CD68D));
			g.fillOval((int) path.end().x() - 2, (int) path.end().y() - 2, 5, 5);
		}
		MouseProfile straight = new MouseProfile(MouseStyle.LINEAR, 1, 1, 1, 0, 0.55);
		for (int i = 0; i < 6; i++) {
			Rect target = slots.get(rng.intBetween(0, slots.size() - 1)).bounds();
			MousePath path = MousePlanner.plan(start, target, straight, rng.fork());
			for (int s = 0; s <= path.duration() / 4; s++) {
				Vec2 p = path.at(s * 4.0);
				g.setColor(new Color(0x7A, 0xA7, 0xE0, 110));
				g.fillRect((int) Math.round(p.x()), (int) Math.round(p.y()), 1, 1);
			}
		}
		Files.createDirectories(file.getParent());
		ImageIO.write(image, "png", file.toFile());
	}
}
