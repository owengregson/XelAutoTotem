package me.vexmc.xelautototem.kernel.ui.card;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import me.vexmc.xelautototem.kernel.config.Labeled;
import me.vexmc.xelautototem.kernel.config.Option;
import me.vexmc.xelautototem.kernel.config.Options;
import me.vexmc.xelautototem.kernel.config.Preset;
import me.vexmc.xelautototem.kernel.config.Range;
import me.vexmc.xelautototem.kernel.config.Section;
import me.vexmc.xelautototem.kernel.config.Settings;
import me.vexmc.xelautototem.kernel.config.SettingsStore;
import me.vexmc.xelautototem.kernel.engine.EngineStats;
import me.vexmc.xelautototem.kernel.engine.TotemEngine;
import me.vexmc.xelautototem.kernel.human.Timing;
import me.vexmc.xelautototem.kernel.port.Canvas;
import me.vexmc.xelautototem.kernel.port.PixelImage;
import me.vexmc.xelautototem.kernel.ui.ConfigUi;
import me.vexmc.xelautototem.kernel.ui.UiInput;
import me.vexmc.xelautototem.kernel.util.Maths;

/**
 * The painted settings screen: a window with a rail of sections on the left
 * and the chosen section's settings laid out in cards beside it, with a live
 * preview of the cursor that never leaves the page.
 *
 * Nothing here is drawn by the game. Each frame the whole window is painted
 * into an image with {@link Painter} and the game is handed that image to
 * show, which is why the screen can have rounded corners, gradients and
 * smooth text and still look the same on every Minecraft version.
 *
 * Like the plain screen it works in immediate mode. There are no widget
 * objects: a method draws a control and handles the mouse over it in the same
 * breath. What carries over between frames is only what the player is in the
 * middle of, and {@link Motion}, which remembers where every animated value
 * has got to.
 *
 * Sizes are in the units the design was drawn in, with the window 1040 by 576
 * of them. The window is scaled as a whole to suit the game window.
 */
public final class CardUi implements ConfigUi.Screen {
	private static final double W = 1040;
	private static final double H = 576;
	/** Clear space around the window in the picture, for its shadow. */
	private static final double ROOM = 72;
	/**
	 * The shortest time between two paintings, in milliseconds. Nothing on the
	 * screen moves fast enough to need more than about 120 a second, and a game
	 * running at several hundred frames should not paint the window for each.
	 */
	private static final double REPAINT_MS = 8;

	/** The sections in the order the rail lists them. */
	private static final Section[] ORDER = {Section.GENERAL, Section.TIMING, Section.MOUSE, Section.TRIGGERS,
			Section.HOTBAR, Section.HUD, Section.ADVANCED};

	/** A titled card of settings. */
	private record Group(String title, List<Option<?>> options) {
	}

	private static final Map<Section, List<Group>> GROUPS = groups();

	private static Map<Section, List<Group>> groups() {
		Map<Section, List<Group>> map = new EnumMap<>(Section.class);
		map.put(Section.GENERAL, List.of(
				new Group("Getting a totem", List.of(Options.ENABLED, Options.HOTBAR_FIRST, Options.INVENTORY_METHOD,
						Options.RETURN_TO_SLOT, Options.CLOSE_INVENTORY)),
				new Group("When something is in the way", List.of(Options.WHEN_BUSY, Options.WHILE_UNFOCUSED))));
		map.put(Section.TRIGGERS, List.of(
				new Group("When to act", List.of(Options.REFILL_EMPTY, Options.REPLACE)),
				new Group("What counts as danger", List.of(Options.DANGER_HEALTH, Options.DANGER_FALL,
						Options.DANGER_CRYSTALS, Options.DANGER_EXPLOSIVES, Options.DANGER_GLIDING)),
				new Group("Afterwards", List.of(Options.RESTORE_ITEM, Options.RESTORE_CALM))));
		map.put(Section.MOUSE, List.of(
				new Group("The path", List.of(Options.MOUSE_STYLE, Options.MOUSE_SPEED, Options.MOUSE_CURVE,
						Options.MOUSE_TREMOR, Options.MOUSE_OVERSHOOT, Options.MOUSE_SCATTER, Options.SLOT_CHOICE)),
				new Group("Your own mouse", List.of(Options.MOUSE_CAPTURE, Options.MOUSE_USER, Options.MOUSE_POINTER))));
		map.put(Section.HOTBAR, List.of(
				new Group("Spare totems", List.of(Options.RESTOCK, Options.RESTOCK_COUNT, Options.RESTOCK_SLOTS,
						Options.RESTOCK_DISPLACE, Options.RESTOCK_CALM))));
		map.put(Section.HUD, List.of(
				new Group("Totem counter", List.of(Options.HUD, Options.HUD_ANCHOR, Options.HUD_ACTIVITY, Options.HUD_LOW)),
				new Group("Feedback", List.of(Options.ALERT_SOUND, Options.ANNOUNCE))));
		map.put(Section.ADVANCED, List.of(
				new Group("Recovery", List.of(Options.CONFIRM_TIMEOUT, Options.RETRIES)),
				new Group("Housekeeping", List.of(Options.ANY_DEATH_PROTECTION, Options.UPDATE_CHECK, Options.DEBUG))));
		// An option added to Options later still has to show up somewhere, even
		// before anyone decides which card it belongs in.
		for (Section section : Section.values()) {
			if (section == Section.TIMING) {
				continue;
			}
			List<Group> listed = new ArrayList<>(map.getOrDefault(section, List.of()));
			List<Option<?>> loose = new ArrayList<>(Options.in(section));
			for (Group group : listed) {
				loose.removeAll(group.options());
			}
			if (!loose.isEmpty()) {
				listed.add(new Group("More", loose));
			}
			map.put(section, listed);
		}
		return map;
	}

	private static final List<Option.Number> STEPS = List.of(Options.REACTION, Options.KEY_GAP, Options.INVENTORY_OPEN,
			Options.DWELL, Options.CLOSE);
	private static final String[] STEP_NOTES = {"Before the first key is pressed", "Select slot, swap hands, select back",
			"Before the cursor starts to move", "Resting on the totem before the swap", "After the swap, before it shuts"};

	// ---- type ---------------------------------------------------------------------------

	private static final Font F_TITLE = Ink.font(Ink.BOLD, 17);
	private static final Font F_BLURB = Ink.font(Ink.REGULAR, 12.5f);
	private static final Font F_BRAND = Ink.font(Ink.BOLD, 13.5f);
	private static final Font F_TINY = Ink.font(Ink.REGULAR, 11);
	private static final Font F_NAV = Ink.font(Ink.MEDIUM, 13);
	private static final Font F_CARD = Ink.font(Ink.SEMIBOLD, 12.5f);
	private static final Font F_NOTE = Ink.font(Ink.MEDIUM, 12);
	private static final Font F_ROW = Ink.font(Ink.MEDIUM, 13.5f);
	private static final Font F_STEP = Ink.font(Ink.SEMIBOLD, 13.5f);
	private static final Font F_DESC = Ink.font(Ink.REGULAR, 12);
	private static final Font F_VALUE = Ink.font(Ink.SEMIBOLD, 13);
	private static final Font F_UNIT = Ink.font(Ink.MEDIUM, 11.5f);
	private static final Font F_SEG = Ink.font(Ink.MEDIUM, 12);
	private static final Font F_BUTTON = Ink.font(Ink.MEDIUM, 12.5f);
	private static final Font F_BUTTON_BOLD = Ink.font(Ink.BOLD, 12.5f);
	private static final Font F_CHIP = Ink.font(Ink.SEMIBOLD, 11);
	private static final Font F_STATE = Ink.font(Ink.SEMIBOLD, 12);

	// ---- what the screen is given ------------------------------------------------------

	private final SettingsStore store;
	private final TotemEngine engine;
	private final String version;
	private final Runnable click;

	private final Painter p = new Painter();
	private final Motion m = new Motion();
	private final PreviewPane preview = new PreviewPane();
	private final PixelImage out = new PixelImage();

	// ---- the picture --------------------------------------------------------------------

	private BufferedImage frame;
	private BufferedImage backdrop;
	private BufferedImage logo;
	private double scale;

	// ---- what the player is in the middle of ------------------------------------------

	private Section tab = Section.GENERAL;
	private boolean tabChanged = true;
	private double tabChangedAt;
	private final Map<Section, Double> scrollTo = new EnumMap<>(Section.class);

	private Option.Number editing;
	private final StringBuilder buffer = new StringBuilder();
	/** True until the first key of an edit: the old value is shown selected and the key replaces it. */
	private boolean editFresh;
	private double editX;
	private double editY;
	private double editW;
	private double editH;

	private Option.Number held;
	private int heldDirection;
	private double heldNext;

	private Option.Choice<?> menu;
	private double menuX;
	private double menuY;
	private double menuW;
	private double menuH;
	private double menuOpenedAt;

	private double presetX;
	private double presetW;

	private boolean closeRequested;
	private double doneCentreX;
	private double doneCentreY;
	private int doneGuiX;
	private int doneGuiY;

	// ---- this frame ---------------------------------------------------------------------

	private double now;
	private double lastNow = Double.NaN;
	private double openedAt;
	private double lastOpen;
	private int lastX;
	private int lastY;
	private final long[] costs = new long[4];
	private double mx;
	private double my;
	private boolean pressed;
	private boolean down;
	private boolean rightPressed;
	private double wheel;
	private int key;
	/** When set, the mouse only counts inside this band: the visible part of a scrolled column. */
	private boolean banded;
	private double bandTop;
	private double bandBottom;
	private String hint;
	private boolean hintIsWarning;
	private String lastHint = "";
	private double hintChangedAt;

	public CardUi(SettingsStore store, TotemEngine engine, String version, Runnable click) {
		this.store = store;
		this.engine = engine;
		this.version = version;
		this.click = click;
		// Touch the typeface now. If the desktop graphics classes are missing on
		// this runtime it fails here, where ConfigUi can still fall back.
		F_TITLE.getSize2D();
		new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).flush();
	}

	/**
	 * Where painting time has gone since the screen opened, for tuning:
	 * nanoseconds spent laying down the backdrop, drawing on it, and copying
	 * the result out, followed by the number of frames painted.
	 */
	public long[] costs() {
		return costs.clone();
	}

	@Override
	public void selectTab(Section section) {
		if (section != tab) {
			tab = section;
			tabChanged = true;
			commitEdit();
			menu = null;
		}
	}

	@Override
	public Section tab() {
		return tab;
	}

	@Override
	public int doneButtonX() {
		return doneGuiX;
	}

	@Override
	public int doneButtonY() {
		return doneGuiY;
	}

	@Override
	public boolean closeRequested() {
		return closeRequested;
	}

	// ---- frame ------------------------------------------------------------------------------

	@Override
	public void render(Canvas c, UiInput in, double nowMs) {
		int pw = c.pixelWidth();
		int ph = c.pixelHeight();

		// As large as reads well: the design's own proportion of the screen, but
		// never smaller than life size while there is room, and never too big to fit.
		double fit = Math.min(pw / (W + 24), ph / (H + 24));
		double nice = Math.min(pw / 1280.0, ph / 720.0);
		double k = Math.max(0.3, Math.min(fit, Math.max(nice, Math.min(1, fit))));
		int iw = (int) Math.ceil((W + 2 * ROOM) * k);
		int ih = (int) Math.ceil((H + 2 * ROOM) * k);
		boolean resized = frame == null || frame.getWidth() != iw || frame.getHeight() != ih || k != scale;
		if (resized) {
			scale = k;
			frame = new BufferedImage(iw, ih, BufferedImage.TYPE_INT_ARGB);
			backdrop = paintBackdrop(iw, ih);
			logo = Glyphs.logo((int) Math.round(37 * k));
			out.resize(iw, ih);
		}

		if (Double.isNaN(lastNow)) {
			openedAt = nowMs;
			lastNow = nowMs;
		} else if (!resized && nowMs - lastNow < REPAINT_MS && !in.pressed && !in.released && !in.rightPressed
				&& in.scroll == 0 && in.key == UiInput.KEY_NONE && in.digits.isEmpty()) {
			// Painted a moment ago and nothing has happened since: show that again.
			c.fill(0, 0, c.width(), c.height(), Ink.alpha(Ink.SCRIM, lastOpen));
			c.image(out, lastX, lastY);
			return;
		}
		now = nowMs;
		m.frame(nowMs - lastNow);
		lastNow = nowMs;
		if (tabChanged) {
			tabChanged = false;
			tabChangedAt = nowMs;
		}
		double open = Motion.easeOut((nowMs - openedAt) / 240);

		int ox = (pw - iw) / 2;
		int oy = (ph - ih) / 2 + (int) Math.round((1 - open) * 12 * k);
		double guiToPixelX = pw / (double) Math.max(1, c.width());
		double guiToPixelY = ph / (double) Math.max(1, c.height());
		mx = ((in.mouseX + 0.5) * guiToPixelX - ox) / k - ROOM;
		my = ((in.mouseY + 0.5) * guiToPixelY - oy) / k - ROOM;
		pressed = in.pressed;
		down = in.down;
		rightPressed = in.rightPressed;
		wheel = in.scroll;
		key = in.key;
		hint = null;
		hintIsWarning = false;
		banded = false;

		Settings settings = store.get();
		keys(in.digits);
		holdRepeat();
		menuInput();
		settings = store.get();

		long t0 = System.nanoTime();
		Graphics2D g = frame.createGraphics();
		g.setComposite(AlphaComposite.Src);
		g.drawImage(backdrop, 0, 0, null);
		g.setComposite(AlphaComposite.SrcOver);
		long t1 = System.nanoTime();
		g.scale(k, k);
		g.translate(ROOM, ROOM);
		p.begin(g, (nowMs % 5200) / 5200);

		rail(settings);
		page(settings);
		menuDraw();
		g.dispose();

		// A press that landed on nothing still ends an edit or closes a menu.
		if (pressed && editing != null) {
			commitEdit();
		}

		long t2 = System.nanoTime();
		publish(open);
		long t3 = System.nanoTime();
		costs[0] += t1 - t0;
		costs[1] += t2 - t1;
		costs[2] += t3 - t2;
		costs[3]++;
		c.fill(0, 0, c.width(), c.height(), Ink.alpha(Ink.SCRIM, open));
		c.image(out, ox, oy);
		lastOpen = open;
		lastX = ox;
		lastY = oy;

		doneGuiX = (int) Math.round(((doneCentreX + ROOM) * k + ox) / guiToPixelX);
		doneGuiY = (int) Math.round(((doneCentreY + ROOM) * k + oy) / guiToPixelY);
		in.capturesKeys = editing != null || menu != null;
		in.endFrame();
	}

	/** Everything that never changes while the window keeps its size: shadow, window, page. */
	private BufferedImage paintBackdrop(int iw, int ih) {
		BufferedImage image = new BufferedImage(iw, ih, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.scale(scale, scale);
		g.translate(ROOM, ROOM);
		Painter painter = new Painter();
		painter.begin(g, 0);
		painter.shadow(0, 0, W, H, 18, 52, 14, 0.5);
		painter.fill(0, 0, W, H, 18, Ink.WINDOW);
		painter.border(0, 0, W, H, 18, Ink.LINE_STRONG, 1);
		painter.fill(196, 8, W - 204, H - 16, 14, Ink.PAGE);
		painter.border(196, 8, W - 204, H - 16, 14, Ink.LINE, 1);
		g.dispose();
		return image;
	}

	/** Copies the painted frame into the picture the game will show, in the byte order it wants. */
	private void publish(double open) {
		int[] from = ((DataBufferInt) frame.getRaster().getDataBuffer()).getData();
		int[] to = out.pixels();
		int fade = (int) Math.round(open * 256);
		if (fade >= 256) {
			// The usual case, once the window has opened: swap red and blue and
			// nothing else. Kept free of branches so the JIT can vectorise it.
			for (int i = 0; i < from.length; i++) {
				int argb = from[i];
				to[i] = (argb & 0xFF00FF00) | ((argb & 0xFF) << 16) | ((argb >> 16) & 0xFF);
			}
			out.changed();
			return;
		}
		for (int i = 0; i < from.length; i++) {
			int argb = from[i];
			int a = argb >>> 24;
			if (a == 0) {
				to[i] = 0;
				continue;
			}
			if (fade < 256) {
				a = (a * fade) >> 8;
			}
			to[i] = (a << 24) | ((argb & 0xFF) << 16) | (argb & 0xFF00) | ((argb >> 16) & 0xFF);
		}
		out.changed();
	}

	// ---- mouse ------------------------------------------------------------------------------

	private boolean over(double x, double y, double w, double h) {
		if (menu != null) {
			return false;
		}
		if (banded && (my < bandTop || my >= bandBottom)) {
			return false;
		}
		return mx >= x && mx < x + w && my >= y && my < y + h;
	}

	/** How lit something under the mouse is, 0 to 1, fading in and out. */
	private double glow(Object id, boolean over) {
		return m.to(id, over ? 1 : 0, 50);
	}

	private boolean take(boolean over) {
		if (over && pressed) {
			pressed = false;
			return true;
		}
		return false;
	}

	private void hint(String text, boolean warning) {
		hint = text;
		hintIsWarning = warning;
	}

	// ---- the rail ---------------------------------------------------------------------------

	private void rail(Settings settings) {
		double lx = 20;
		double ly = 20;
		p.fill(Glyphs.squircle(lx - 1, ly - 1, 42), 0xF00A0B0C);
		p.fill(Glyphs.squircle(lx, ly, 40), p.gold(lx, ly, 40));
		if (logo != null) {
			p.image(logo, lx + 1.5, ly + 1.5, 37, 37);
		} else {
			// The logo could not be read: the totem's two eyes on the gold stand in.
			p.fill(lx + 11, ly + 15, 6, 6, 1.5, 0xFF1E7A49);
			p.fill(lx + 23, ly + 15, 6, 6, 1.5, 0xFF1E7A49);
		}
		p.stroke(Glyphs.squircle(lx + 1.5, ly + 1.5, 37), 0x8C0A0B0C, 1);

		float nameWidth = p.width("XelAutoTotem", F_BRAND);
		p.text("XelAutoTotem", 70, 33, F_BRAND, p.gold(70, 24, nameWidth));
		p.text("version " + version, 70, 50, F_TINY, Ink.TEXT_FAINT);

		int active = Arrays.asList(ORDER).indexOf(tab);
		double top = 84;
		double pitch = 39;
		double pillY = m.to("nav.pill", top + active * pitch, 55);
		p.fill(14, pillY, 168, 36, 10, new GradientPaint(14, 0, new Color(Ink.alpha(Ink.GOLD, 0.16), true), 182, 0,
				new Color(Ink.alpha(Ink.GOLD, 0.03), true)));
		p.border(14, pillY, 168, 36, 10, Ink.alpha(Ink.GOLD, 0.18), 1);

		for (int i = 0; i < ORDER.length; i++) {
			Section section = ORDER[i];
			double y = top + i * pitch;
			boolean over = over(14, y, 168, 36);
			double lit = glow("nav.hover." + i, over);
			double on = m.to("nav.on." + i, i == active ? 1 : 0, 60);
			p.fill(14, y, 168, 36, 10, Ink.alpha(0xFFFFFFFF, 0.04 * lit * (1 - on)));
			int rest = Ink.mix(Ink.TEXT_SOFT, Ink.TEXT, lit);
			Glyphs.section(p, section, 25, y + 10, 16, Ink.mix(rest, Ink.GOLD, on), Ink.WINDOW);
			p.text(section.title(), 51, y + 18, F_NAV, Ink.mix(rest, Ink.GOLD_LIGHT, on));
			if (take(over) && i != active) {
				selectTab(section);
				click.run();
			}
		}

		// Where things stand, at the foot of the rail.
		double sy = H - 24;
		int colour = stateColour();
		if (engine.phase() == TotemEngine.Phase.IDLE) {
			double beat = (now % 2400) / 2400;
			p.ring(27, sy, 3.5 + 5 * beat, Ink.alpha(colour, 0.5 * (1 - beat)), 1.2);
		}
		p.circle(27, sy, 3.5, colour);
		float stateWidth = p.text(stateText(settings), 39, sy, F_STATE, Ink.TEXT);
		int totems = engine.totems();
		p.text(" · " + totems + (totems == 1 ? " totem" : " totems"), 39 + stateWidth, sy, F_DESC, Ink.TEXT_SOFT);
	}

	private String stateText(Settings settings) {
		switch (engine.phase()) {
			case OFF:
				return settings.get(Options.ENABLED) ? "Standing by" : "Switched off";
			case IDLE:
				return "Armed";
			case REACTING:
				return "Reacting";
			case WAITING:
				return "Waiting";
			case ACTING:
				return "Working";
			case CONFIRMING:
				return "Confirming";
			case GAVE_UP:
			default:
				return "Gave up";
		}
	}

	private int stateColour() {
		switch (engine.phase()) {
			case IDLE:
				return Ink.GREEN;
			case REACTING:
			case WAITING:
			case CONFIRMING:
				return Ink.AMBER;
			case ACTING:
				return Ink.GOLD;
			case GAVE_UP:
				return Ink.RED;
			case OFF:
			default:
				return Ink.TEXT_FAINT;
		}
	}

	// ---- the page ---------------------------------------------------------------------------

	private void page(Settings settings) {
		double x0 = 216;
		double y0 = 26;
		double cw = 796;
		double bottom = H - 22;

		p.text(tab.title(), x0, y0 + 10, F_TITLE, Ink.TEXT);
		p.text(tab.blurb(), x0, y0 + 32, F_BLURB, Ink.TEXT_SOFT);
		presets(x0 + cw, y0 + 3, settings);

		double gy = y0 + 58;
		double footY = bottom - 32;
		double gh = footY - 12 - gy;
		double rightX = x0 + cw - 312;
		double leftW = cw - 312 - 12;

		// A fresh page settles into place.
		double arrive = Motion.easeOut((now - tabChangedAt) / 220);
		p.opacity(arrive);
		p.shift(0, (1 - arrive) * 8);

		double previewH = 214;
		previewCard(rightX, gy, 312, previewH, settings);
		if (tab == Section.TIMING) {
			delaysCard(x0, gy, leftW, gh, settings);
			variationCard(rightX, gy + previewH + 12, 312, gh - previewH - 12, settings);
		} else {
			column(x0, gy, leftW, gh, settings);
			statusCard(rightX, gy + previewH + 12, 312, gh - previewH - 12, settings);
		}

		p.endShift();
		p.endOpacity();

		footer(x0, footY, cw, settings);
	}

	private void card(double x, double y, double w, double h, String title, String note) {
		p.fill(x, y, w, h, 14, Ink.CARD);
		p.border(x, y, w, h, 14, Ink.LINE, 1);
		p.text(title, x + 16, y + 23, F_CARD, Ink.TEXT_HEAD);
		if (note != null) {
			p.textRight(note, x + w - 16, y + 23, F_NOTE, Ink.GOLD_SOFT);
		}
	}

	// ---- presets ----------------------------------------------------------------------------

	private void presets(double right, double top, Settings settings) {
		Preset[] presets = Preset.values();
		double[] widths = new double[presets.length];
		double total = 6 + 2 * (presets.length - 1);
		for (int i = 0; i < presets.length; i++) {
			widths[i] = p.width(presets[i].label(), F_BUTTON_BOLD) + 28;
			total += widths[i];
		}
		double left = right - total;
		p.fill(left, top, total, 34, 11, Ink.WELL);

		Preset active = Preset.of(settings);
		double x = left + 3;
		double targetX = x;
		double targetW = widths[0];
		for (int i = 0; i < presets.length; i++) {
			if (presets[i] == active) {
				targetX = x;
				targetW = widths[i];
			}
			x += widths[i] + 2;
		}
		// With no preset in force the marker fades out where it last stood.
		if (active != null || presetW == 0) {
			presetX = targetX;
			presetW = targetW;
		}
		double on = m.to("preset.on", active != null ? 1 : 0, 60);
		double thumbX = m.to("preset.x", presetX, 50);
		double thumbW = m.to("preset.w", presetW, 50);
		if (on > 0.01) {
			p.opacity(on);
			p.fill(thumbX, top + 3, thumbW, 28, 8, p.gold(thumbX, top, thumbW));
			p.endOpacity();
		}

		x = left + 3;
		for (int i = 0; i < presets.length; i++) {
			Preset preset = presets[i];
			boolean over = over(x, top + 3, widths[i], 28);
			double lit = glow("preset.hover." + i, over);
			double chosen = m.to("preset.chosen." + i, preset == active ? 1 : 0, 50);
			Font font = chosen > 0.5 ? F_BUTTON_BOLD : F_BUTTON;
			p.textCentre(preset.label(), x + widths[i] / 2, top + 17, font,
					Ink.mix(Ink.mix(Ink.TEXT_SOFT, Ink.TEXT, lit), Ink.ON_GOLD, chosen));
			if (over) {
				hint(preset.label() + ": " + preset.hint(), false);
			}
			if (take(over)) {
				commitEdit();
				store.set(preset.apply(store.get()));
				click.run();
			}
			x += widths[i] + 2;
		}
		if (on < 0.99) {
			p.textRight("Custom", left - 10, top + 17, F_NOTE, Ink.alpha(Ink.TEXT_FAINT, 1 - on));
		}
	}

	// ---- timing: the delays, in order ---------------------------------------------------

	private void delaysCard(double x, double y, double w, double h, Settings settings) {
		boolean cursor = settings.get(Options.INVENTORY_METHOD).usesCursor();
		int total = cursor
				? settings.get(Options.REACTION) + settings.get(Options.INVENTORY_OPEN) + settings.get(Options.DWELL)
						+ settings.get(Options.CLOSE)
				: settings.get(Options.REACTION) + settings.get(Options.KEY_GAP);
		String note = total == 0 ? "no delays" : "about " + total + " ms" + (cursor ? ", plus cursor travel" : "");
		card(x, y, w, h, "Delays, in order", note);

		double top = y + 40;
		double rowH = (y + h - 8 - top) / STEPS.size();
		for (int i = 0; i < STEPS.size(); i++) {
			Option.Number option = STEPS.get(i);
			double ry = top + i * rowH;
			if (i > 0) {
				p.fill(x + 16, ry, w - 32, 1, 0, Ink.LINE);
			}
			boolean relevant = option.relevant(settings);
			boolean over = over(x + 4, ry + 1, w - 8, rowH - 1);
			boolean focus = over || editing == option;
			double lit = glow("step." + i, focus);
			double cy = ry + rowH / 2;
			if (!relevant) {
				p.opacity(0.42);
			}

			// The step's number, gold while the step has the player's attention.
			p.circle(x + 26, cy, 10, Ink.alpha(0xFFFFFFFF, 0.10 * (1 - lit)));
			p.circle(x + 26, cy, 9, Ink.CARD);
			if (lit > 0.01) {
				p.opacity(lit);
				p.circle(x + 26, cy, 10, Painter.goldStill(x + 16, cy - 10, 20, 20));
				p.endOpacity();
			}
			p.textCentre(String.valueOf(i + 1), x + 26, cy, F_CHIP, Ink.mix(Ink.TEXT_SOFT, Ink.ON_GOLD, lit));

			p.text(option.label(), x + 48, cy - 9, F_STEP, Ink.TEXT);
			p.text(STEP_NOTES[i], x + 48, cy + 9, F_DESC, Ink.TEXT_SOFT);

			double sx = x + w - 16 - 118;
			p.textRight(band(settings, option), sx - 12, cy, F_DESC, Ink.mix(Ink.TEXT_FAINT, Ink.GOLD_SOFT, lit));
			stepper(option, sx, cy - 16, 118, 32, settings, focus);
			if (!relevant) {
				p.endOpacity();
			}
			if (over) {
				describe(option, settings);
				arrowKeys(option);
			}
		}
	}

	private static String band(Settings settings, Option.Number option) {
		int typical = settings.get(option);
		if (typical == 0) {
			return "instant";
		}
		Range band = Timing.band(settings, option);
		return band.width() == 0 ? "always " + typical : band.min() + " to " + band.max();
	}

	private void variationCard(double x, double y, double w, double h, Settings settings) {
		card(x, y, w, h, "Variation", null);
		List<Option<?>> rows = List.of(Options.VARIATION, Options.SPREAD, Options.LAPSE, Options.BUDGET);
		double top = y + 38;
		double rowH = (y + h - 6 - top) / rows.size();
		for (int i = 0; i < rows.size(); i++) {
			double ry = top + i * rowH;
			if (i > 0) {
				p.fill(x + 16, ry, w - 32, 1, 0, Ink.LINE);
			}
			row(rows.get(i), x, ry, w, rowH, settings, false);
		}
	}

	// ---- every other section: cards of rows, scrolled if they run long -----------------

	private void column(double x, double y, double w, double h, Settings settings) {
		List<Group> groups = GROUPS.get(tab);
		double rowH = 42;
		double content = 0;
		for (Group group : groups) {
			content += 38 + group.options().size() * rowH + 8 + 12;
		}
		content -= 12;
		double most = Math.max(0, content - h);
		double target = Maths.clamp(scrollTo.getOrDefault(tab, 0.0), 0, most);
		scrollTo.put(tab, target);
		double offset = m.to("scroll." + tab, target, 45);

		p.clip(x - 4, y, w + 8, h);
		banded = true;
		bandTop = y;
		bandBottom = y + h;
		double cy = y - offset;
		for (Group group : groups) {
			double ch = 38 + group.options().size() * rowH + 8;
			if (cy + ch > y && cy < y + h) {
				card(x, cy, w, ch, group.title(), null);
				double ry = cy + 38;
				for (int i = 0; i < group.options().size(); i++) {
					if (i > 0) {
						p.fill(x + 16, ry, w - 32, 1, 0, Ink.LINE);
					}
					row(group.options().get(i), x, ry, w, rowH, settings, true);
					ry += rowH;
				}
			}
			cy += ch + 12;
		}
		banded = false;
		p.unclip();

		if (most > 0) {
			// The page colour fades in over whatever is cut off, and a slim bar
			// shows how far down the column is.
			if (offset > 0.5) {
				p.fill(x - 4, y, w + 8, 18, 0,
						new GradientPaint(0, (float) y, new Color(Ink.PAGE, true), 0, (float) (y + 18),
								new Color(Ink.alpha(Ink.PAGE, 0), true)));
			}
			if (offset < most - 0.5) {
				p.fill(x - 4, y + h - 18, w + 8, 18, 0,
						new GradientPaint(0, (float) (y + h - 18), new Color(Ink.alpha(Ink.PAGE, 0), true), 0,
								(float) (y + h), new Color(Ink.PAGE, true)));
			}
			double barH = Math.max(28, h * h / content);
			double barY = y + (h - barH) * offset / most;
			p.fill(x + w + 3, barY, 3, barH, 1.5, Ink.alpha(0xFFFFFFFF, 0.16));
			if (wheel != 0 && over(x - 4, y, w + 12, h)) {
				scrollTo.put(tab, Maths.clamp(target - wheel * 64, 0, most));
				wheel = 0;
				menu = null;
			}
		}
	}

	/**
	 * One setting: its name on the left, its control on the right.
	 *
	 * @param lightUp whether the row gets a background while the mouse is on it
	 */
	private void row(Option<?> option, double x, double y, double w, double h, Settings settings, boolean lightUp) {
		boolean relevant = option.relevant(settings);
		boolean over = over(x + 4, y + 1, w - 8, h - 1);
		double lit = glow(option, over);
		double cy = y + h / 2;
		if (lightUp) {
			p.fill(x + 6, y + 3, w - 12, h - 5, 9, Ink.alpha(0xFFFFFFFF, 0.03 * lit));
		}
		if (!relevant) {
			p.opacity(0.42);
		}
		if (!settings.isDefault(option)) {
			// A small gold dot marks a setting that is not at its default.
			p.circle(x + 9, cy, 1.8, Ink.GOLD);
		}
		p.text(label(option), x + 16, cy, F_ROW, Ink.TEXT);

		double right = x + w - 16;
		if (option instanceof Option.Toggle) {
			toggle((Option.Toggle) option, right - 38, cy - 11, settings, over);
		} else if (option instanceof Option.Number) {
			stepper((Option.Number) option, right - 104, cy - 15, 104, 30, settings, false);
			if (over) {
				arrowKeys((Option.Number) option);
			}
		} else if (option instanceof Option.Choice) {
			choice((Option.Choice<?>) option, right, cy, settings);
		} else if (option instanceof Option.Slots) {
			slots((Option.Slots) option, right, cy, settings);
		}
		if (!relevant) {
			p.endOpacity();
		}
		if (over) {
			describe(option, settings);
		}
	}

	/** Danger checks sit in a card that already says what they are, so the prefix would only repeat it. */
	private static String label(Option<?> option) {
		String label = option.label();
		String prefix = "Danger: ";
		if (label.startsWith(prefix)) {
			return Character.toUpperCase(label.charAt(prefix.length())) + label.substring(prefix.length() + 1);
		}
		return label;
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private void describe(Option<?> option, Settings settings) {
		if (!option.relevant(settings)) {
			hint("No effect with the current settings. " + option.description(), true);
			return;
		}
		String text = option.description();
		Object value = settings.get((Option) option);
		if (value instanceof Labeled) {
			text += " " + ((Labeled) value).label() + ": " + ((Labeled) value).hint();
		}
		hint(text, false);
	}

	// ---- controls ---------------------------------------------------------------------------

	private void toggle(Option.Toggle option, double x, double y, Settings settings, boolean rowOver) {
		boolean on = settings.get(option);
		double t = m.to(key(option, "on"), on ? 1 : 0, 45);
		p.fill(x, y, 38, 22, 11, Ink.WELL);
		p.border(x, y, 38, 22, 11, Ink.LINE_STRONG, 1);
		if (t > 0.01) {
			p.opacity(t);
			p.fill(x, y, 38, 22, 11, p.gold(x, y, 38));
			p.endOpacity();
		}
		p.circle(x + 11 + 16 * t, y + 11, 8, Ink.mix(Ink.TEXT_SOFT, Ink.ON_GOLD, t));
		if (take(rowOver)) {
			commitEdit();
			store.set(store.get().with(option, !on));
			click.run();
		}
	}

	private static String key(Object owner, String part) {
		return owner + "#" + part;
	}

	/** A number between a minus and a plus. Click the number to type one. */
	private void stepper(Option.Number option, double x, double y, double w, double h, Settings settings,
			boolean rowFocus) {
		int value = settings.get(option);
		boolean editingThis = editing == option;
		boolean overAll = over(x, y, w, h);
		double zone = 30;
		boolean overMinus = overAll && mx < x + zone;
		boolean overPlus = overAll && mx >= x + w - zone;
		double focus = m.to(key(option, "focus"), rowFocus || overAll || editingThis ? 1 : 0, 50);
		double r = h * 0.31;

		p.fill(x - 3, y - 3, w + 6, h + 6, r + 3, Ink.alpha(Ink.GOLD, 0.12 * focus));
		p.fill(x, y, w, h, r, Ink.WELL);
		p.border(x, y, w, h, r, Ink.mix(Ink.LINE_STRONG, Ink.alpha(Ink.GOLD, 0.6), focus), 1);

		double minusLit = glow(key(option, "minus"), overMinus);
		double plusLit = glow(key(option, "plus"), overPlus);
		double minusPress = m.to(key(option, "minus.press"), 0, 70);
		double plusPress = m.to(key(option, "plus.press"), 0, 70);
		int resting = Ink.mix(Ink.TEXT_SOFT, Ink.GOLD, focus);
		p.scaleAbout(x + zone / 2, y + h / 2, 1 - 0.25 * minusPress);
		Glyphs.minus(p, x + zone / 2, y + h / 2, Ink.mix(resting, Ink.GOLD_LIGHT, minusLit));
		p.endShift();
		p.scaleAbout(x + w - zone / 2, y + h / 2, 1 - 0.25 * plusPress);
		Glyphs.plus(p, x + w - zone / 2, y + h / 2, Ink.mix(resting, Ink.GOLD_LIGHT, plusLit));
		p.endShift();

		// The number, with its unit in a quieter voice.
		double flash = m.to(key(option, "flash"), 0, 160);
		String unit = option.unit().trim();
		boolean named = value == 0 && option.zeroLabel() != null && !editingThis;
		String number = editingThis ? buffer.toString() : named ? option.zeroLabel() : String.valueOf(value);
		float numberW = p.width(number, F_VALUE);
		float unitW = named || unit.isEmpty() ? 0 : p.width(unit, F_UNIT) + 4;
		double tx = x + w / 2 - (numberW + unitW) / 2;
		double cy = y + h / 2;
		if (editingThis && editFresh && !number.isEmpty()) {
			p.fill(tx - 2, cy - 9, numberW + 4, 18, 3, Ink.alpha(Ink.GOLD, 0.28));
		}
		int ink = named ? Ink.TEXT_SOFT : Ink.mix(Ink.mix(Ink.TEXT, Ink.GOLD_LIGHT, focus), Ink.GOLD_LIGHT, flash);
		p.text(number, tx, cy, F_VALUE, ink);
		if (unitW > 0) {
			p.text(unit, tx + numberW + 4, cy + 0.5, F_UNIT, Ink.TEXT_FAINT);
		}
		if (editingThis) {
			editX = x;
			editY = y;
			editW = w;
			editH = h;
			if (!editFresh && now % 1000 < 520) {
				p.fill(tx + numberW + 1, cy - 8, 1.2, 16, 0, Ink.GOLD_LIGHT);
			}
		}

		if (overAll && wheel != 0 && !editingThis) {
			nudge(option, wheel > 0 ? 1 : -1);
			wheel = 0;
		}
		if (take(overAll)) {
			if (overMinus || overPlus) {
				commitEdit();
				int direction = overPlus ? 1 : -1;
				nudge(option, direction);
				m.set(key(option, direction > 0 ? "plus.press" : "minus.press"), 1);
				held = option;
				heldDirection = direction;
				heldNext = now + 380;
				click.run();
			} else if (!editingThis) {
				commitEdit();
				editing = option;
				editFresh = true;
				buffer.setLength(0);
				buffer.append(value);
				click.run();
			}
		}
	}

	private void nudge(Option.Number option, int direction) {
		Settings settings = store.get();
		int before = settings.get(option);
		store.set(settings.with(option, before + direction * option.step()));
		if (store.get().get(option) != before) {
			m.set(key(option, "flash"), 1);
		}
	}

	private void arrowKeys(Option.Number option) {
		if (editing == null && (key == UiInput.KEY_LEFT || key == UiInput.KEY_RIGHT)) {
			nudge(option, key == UiInput.KEY_RIGHT ? 1 : -1);
			key = UiInput.KEY_NONE;
		}
	}

	/** Holding minus or plus keeps stepping, slowly at first. */
	private void holdRepeat() {
		if (held == null) {
			return;
		}
		if (!down) {
			held = null;
		} else if (now >= heldNext) {
			nudge(held, heldDirection);
			heldNext = now + 55;
		}
	}

	private void keys(String digits) {
		if (editing == null) {
			return;
		}
		for (int i = 0; i < digits.length(); i++) {
			if (editFresh) {
				buffer.setLength(0);
				editFresh = false;
			}
			if (buffer.length() < 5) {
				buffer.append(digits.charAt(i));
			}
		}
		if (key == UiInput.KEY_BACKSPACE) {
			if (editFresh) {
				buffer.setLength(0);
				editFresh = false;
			} else if (buffer.length() > 0) {
				buffer.setLength(buffer.length() - 1);
			}
			key = UiInput.KEY_NONE;
		} else if (key == UiInput.KEY_ENTER) {
			commitEdit();
			key = UiInput.KEY_NONE;
		} else if (key == UiInput.KEY_ESCAPE) {
			editing = null;
			key = UiInput.KEY_NONE;
		} else if (key == UiInput.KEY_UP || key == UiInput.KEY_DOWN) {
			Option.Number option = editing;
			commitEdit();
			nudge(option, key == UiInput.KEY_UP ? 1 : -1);
			key = UiInput.KEY_NONE;
		}
		// A press anywhere but on the box being typed in finishes the edit. The
		// press itself is left alone, so it still does whatever it landed on.
		if (editing != null && pressed && !(mx >= editX && mx < editX + editW && my >= editY && my < editY + editH)) {
			commitEdit();
		}
	}

	private void commitEdit() {
		if (editing == null) {
			return;
		}
		Option.Number option = editing;
		editing = null;
		if (buffer.length() == 0) {
			return;
		}
		try {
			int typed = Integer.parseInt(buffer.toString());
			Settings settings = store.get();
			if (settings.get(option) != typed) {
				store.set(settings.with(option, typed));
				m.set(key(option, "flash"), 1);
			}
		} catch (NumberFormatException ignored) {
			// More digits than an int holds: leave the value as it was.
		}
	}

	// ---- choices ----------------------------------------------------------------------------

	private <E extends Enum<E> & Labeled> void choice(Option.Choice<E> option, double right, double cy,
			Settings settings) {
		E[] values = option.values();
		double total = 4 + 2 * (values.length - 1);
		for (E value : values) {
			total += p.width(value.label(), F_SEG) + 20;
		}
		if (values.length <= 4 && total <= 250) {
			segments(option, right - total, cy - 15, total, settings);
		} else {
			dropdown(option, right, cy, settings);
		}
	}

	/** Few choices: all of them side by side, the chosen one raised. */
	private <E extends Enum<E> & Labeled> void segments(Option.Choice<E> option, double x, double y, double w,
			Settings settings) {
		E[] values = option.values();
		E current = settings.get(option);
		p.fill(x, y, w, 30, 9, Ink.WELL);
		double sx = x + 2;
		double targetX = sx;
		double targetW = 0;
		double[] widths = new double[values.length];
		for (int i = 0; i < values.length; i++) {
			widths[i] = p.width(values[i].label(), F_SEG) + 20;
			if (values[i] == current) {
				targetX = sx;
				targetW = widths[i];
			}
			sx += widths[i] + 2;
		}
		double thumbX = m.to(key(option, "seg.x"), targetX, 45);
		double thumbW = m.to(key(option, "seg.w"), targetW, 45);
		p.fill(thumbX, y + 2, thumbW, 26, 7, Ink.RAISED);
		p.border(thumbX, y + 2, thumbW, 26, 7, Ink.alpha(Ink.GOLD, 0.35), 1);

		sx = x + 2;
		for (int i = 0; i < values.length; i++) {
			boolean over = over(sx, y + 2, widths[i], 26);
			double lit = glow(key(option, "seg.hover." + i), over);
			double chosen = m.to(key(option, "seg.on." + i), values[i] == current ? 1 : 0, 45);
			p.textCentre(values[i].label(), sx + widths[i] / 2, y + 15, F_SEG,
					Ink.mix(Ink.mix(Ink.TEXT_SOFT, Ink.TEXT, lit), Ink.GOLD_LIGHT, chosen));
			if (take(over) && values[i] != current) {
				commitEdit();
				store.set(store.get().with(option, values[i]));
				click.run();
			}
			sx += widths[i] + 2;
		}
	}

	/** Many choices: the chosen one in a box that opens a list. */
	private <E extends Enum<E> & Labeled> void dropdown(Option.Choice<E> option, double right, double cy,
			Settings settings) {
		E[] values = option.values();
		E current = settings.get(option);
		double widest = 0;
		for (E value : values) {
			widest = Math.max(widest, p.width(value.label(), F_SEG));
		}
		double w = Math.max(120, widest + 46);
		double x = right - w;
		double y = cy - 15;
		boolean open = menu == option;
		boolean over = over(x, y, w, 30);
		double lit = glow(key(option, "drop"), over || open);
		p.fill(x, y, w, 30, 9, Ink.WELL);
		p.border(x, y, w, 30, 9, Ink.mix(Ink.LINE_STRONG, Ink.alpha(Ink.GOLD, 0.6), lit), 1);
		p.text(current.label(), x + 12, cy, F_SEG, Ink.mix(Ink.TEXT, Ink.GOLD_LIGHT, lit));
		Glyphs.chevron(p, x + w - 15, cy, m.to(key(option, "drop.turn"), open ? 1 : 0, 50),
				Ink.mix(Ink.TEXT_SOFT, Ink.GOLD, lit));

		if (over && wheel != 0) {
			store.set(store.get().with(option, option.next(current, wheel > 0 ? -1 : 1)));
			wheel = 0;
		}
		if (take(over)) {
			commitEdit();
			menu = option;
			menuW = w;
			menuH = values.length * 30 + 8;
			menuX = x;
			// Below the box when there is room, otherwise above it.
			menuY = y + 34 + menuH > H - 14 ? y - 4 - menuH : y + 34;
			menuOpenedAt = now;
			click.run();
		}
	}

	/** Handles the open list before anything under it can react to the same press. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	private void menuInput() {
		if (menu == null) {
			return;
		}
		if (key == UiInput.KEY_ESCAPE || wheel != 0) {
			menu = null;
			key = UiInput.KEY_NONE;
			return;
		}
		if (pressed || rightPressed) {
			boolean inside = mx >= menuX && mx < menuX + menuW && my >= menuY && my < menuY + menuH;
			if (inside && pressed) {
				Object[] values = menu.values();
				int index = Maths.clamp((int) ((my - menuY - 4) / 30), 0, values.length - 1);
				store.set(store.get().with((Option) menu, values[index]));
				click.run();
			}
			menu = null;
			pressed = false;
			rightPressed = false;
			return;
		}
		Object[] values = menu.values();
		if (mx >= menuX && mx < menuX + menuW && my >= menuY + 4 && my < menuY + 4 + values.length * 30) {
			int index = Maths.clamp((int) ((my - menuY - 4) / 30), 0, values.length - 1);
			hint(((Labeled) values[index]).label() + ": " + ((Labeled) values[index]).hint(), false);
		}
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private void menuDraw() {
		if (menu == null) {
			return;
		}
		double open = Motion.easeOut((now - menuOpenedAt) / 130);
		Object current = store.get().get((Option) menu);
		Object[] values = menu.values();
		p.opacity(open);
		p.shift(0, (1 - open) * -6);
		p.shadow(menuX, menuY, menuW, menuH, 10, 18, 8, 0.7);
		p.fill(menuX, menuY, menuW, menuH, 10, Ink.RAISED);
		p.border(menuX, menuY, menuW, menuH, 10, Ink.alpha(0xFFFFFFFF, 0.09), 1);
		for (int i = 0; i < values.length; i++) {
			double iy = menuY + 4 + i * 30;
			boolean over = mx >= menuX && mx < menuX + menuW && my >= iy && my < iy + 30;
			double lit = m.to("menu.hover." + i, over ? 1 : 0, 40);
			boolean chosen = values[i] == current;
			p.fill(menuX + 4, iy, menuW - 8, 30, 7, Ink.alpha(0xFFFFFFFF, 0.06 * lit));
			p.text(((Labeled) values[i]).label(), menuX + 12, iy + 15, F_SEG,
					chosen ? Ink.GOLD_LIGHT : Ink.mix(Ink.TEXT_SOFT, Ink.TEXT, lit));
			if (chosen) {
				Glyphs.tick(p, menuX + menuW - 16, iy + 15, Ink.GOLD);
			}
		}
		p.endShift();
		p.endOpacity();
	}

	/** The nine hotbar slots, each switched on or off. */
	private void slots(Option.Slots option, double right, double cy, Settings settings) {
		int mask = settings.get(option);
		double box = 24;
		double gap = 4;
		double x = right - 9 * box - 8 * gap;
		for (int slot = 0; slot < 9; slot++) {
			double bx = x + slot * (box + gap);
			boolean on = (mask & (1 << slot)) != 0;
			boolean over = over(bx, cy - box / 2, box, box);
			double lit = glow(key(option, "slot.hover." + slot), over);
			double t = m.to(key(option, "slot.on." + slot), on ? 1 : 0, 45);
			p.fill(bx, cy - box / 2, box, box, 7, Ink.WELL);
			p.border(bx, cy - box / 2, box, box, 7, Ink.mix(Ink.LINE_STRONG, Ink.alpha(Ink.GOLD, 0.5), lit), 1);
			if (t > 0.01) {
				p.opacity(t);
				p.fill(bx, cy - box / 2, box, box, 7, Painter.goldStill(bx, cy - box / 2, box, box));
				p.endOpacity();
			}
			p.textCentre(String.valueOf(slot + 1), bx + box / 2, cy, F_CHIP, Ink.mix(Ink.TEXT_FAINT, Ink.ON_GOLD, t));
			if (take(over)) {
				commitEdit();
				store.set(store.get().with(option, mask ^ (1 << slot)));
				click.run();
			}
		}
	}

	// ---- the right-hand cards -----------------------------------------------------------

	private void previewCard(double x, double y, double w, double h, Settings settings) {
		boolean live = Options.MOUSE_STYLE.relevant(settings);
		double travel = preview.durationMs();
		String note = !live ? "no cursor with this method" : travel <= 0 ? "instant" : "this move " + Math.round(travel) + " ms";
		card(x, y, w, h, "Preview", note);
		double wx = x + 16;
		double wy = y + 38;
		double ww = w - 32;
		double wh = h - 38 - 14;
		p.fill(wx, wy, ww, wh, 10, Ink.WELL);
		// A thread of light along the top of the preview, breathing slowly.
		double breath = 0.55 + 0.45 * Math.sin(now / 480.0);
		p.fill(wx + ww * 0.2, wy, ww * 0.6, 1, 0, new GradientPaint((float) (wx + ww * 0.2), 0,
				new Color(Ink.alpha(Ink.GOLD, 0), true), (float) (wx + ww * 0.5), 0,
				new Color(Ink.alpha(Ink.GOLD, breath), true), true));
		if (!live) {
			p.opacity(0.45);
		}
		p.clip(wx, wy, ww, wh);
		preview.draw(p, wx + 12, wy, ww - 24, wh, settings, now, live);
		p.unclip();
		if (!live) {
			p.endOpacity();
		}
	}

	private void statusCard(double x, double y, double w, double h, Settings settings) {
		card(x, y, w, h, "Right now", null);
		EngineStats stats = engine.stats();
		List<String[]> facts = new ArrayList<>();
		facts.add(new String[] {"State", stateText(settings)});
		facts.add(new String[] {"Totems", engine.totems() + " (" + engine.hotbarTotems() + " on hotbar)"});
		facts.add(new String[] {"Pops", String.valueOf(stats.pops())});
		facts.add(new String[] {"Refills", String.valueOf(stats.refills())});
		facts.add(new String[] {"Last refill", stats.refills() > 0 ? Math.round(stats.lastRefillMillis()) + " ms" : "none yet"});
		facts.add(new String[] {"Average", stats.refills() > 0 ? Math.round(stats.averageRefillMillis()) + " ms" : "none yet"});
		double top = y + 38;
		double rowH = (y + h - 8 - top) / facts.size();
		for (int i = 0; i < facts.size(); i++) {
			double cy = top + i * rowH + rowH / 2;
			if (i > 0) {
				p.fill(x + 16, top + i * rowH, w - 32, 1, 0, Ink.LINE);
			}
			p.text(facts.get(i)[0], x + 16, cy, F_DESC, Ink.TEXT_SOFT);
			p.textRight(facts.get(i)[1], x + w - 16, cy, F_NOTE, i == 0 ? stateColour() : Ink.TEXT);
		}
	}

	// ---- the footer -------------------------------------------------------------------------

	private void footer(double x, double y, double w, Settings settings) {
		double doneW = p.width("Done", F_BUTTON_BOLD) + 44;
		double doneX = x + w - doneW;
		boolean overDone = over(doneX, y, doneW, 32);
		double lit = glow("done", overDone);
		double pressAmount = m.to("done.press", 0, 80);
		doneCentreX = doneX + doneW / 2;
		doneCentreY = y + 16;
		p.scaleAbout(doneCentreX, doneCentreY, 1 - 0.04 * pressAmount);
		p.fill(doneX - 4, y - 2, doneW + 8, 40, 14, Ink.alpha(Ink.GOLD, 0.07 + 0.06 * lit));
		p.fill(doneX, y, doneW, 32, 10, p.gold(doneX, y, doneW));
		p.fill(doneX, y, doneW, 32, 10, Ink.alpha(0xFFFFFFFF, 0.16 * lit));
		p.textCentre("Done", doneCentreX, doneCentreY, F_BUTTON_BOLD, Ink.ON_GOLD);
		p.endShift();
		if (take(overDone)) {
			commitEdit();
			m.set("done.press", 1);
			click.run();
			closeRequested = true;
		}

		String resetLabel = "Reset " + tab.title().toLowerCase(java.util.Locale.ROOT);
		double resetW = p.width(resetLabel, F_BUTTON) + 28;
		double resetX = doneX - 8 - resetW;
		if (quiet("reset", resetLabel, resetX, y, resetW)) {
			Settings next = store.get();
			for (Option<?> option : Options.in(tab)) {
				next = next.reset(option);
			}
			store.set(next);
		}
		double left = resetX;
		if (tab == Section.ADVANCED) {
			double allW = p.width("Reset everything", F_BUTTON) + 28;
			left = resetX - 8 - allW;
			if (quiet("reset.all", "Reset everything", left, y, allW)) {
				store.set(Settings.defaults());
			}
		}

		// What the thing under the mouse does, in one or two lines.
		String text = hint != null ? hint : "Point at a setting to read what it does. Changes apply as you make them.";
		if (!text.equals(lastHint)) {
			lastHint = text;
			hintChangedAt = now;
		}
		double shown = Motion.easeOut((now - hintChangedAt) / 140);
		int colour = Ink.alpha(hint == null ? Ink.TEXT_FAINT : hintIsWarning ? Ink.AMBER : Ink.TEXT_SOFT, shown);
		List<String> lines = wrap(text, F_DESC, left - 20 - x, 2);
		if (lines.size() == 1) {
			p.text(lines.get(0), x, y + 16, F_DESC, colour);
		} else {
			p.text(lines.get(0), x, y + 8.5, F_DESC, colour);
			p.text(lines.get(1), x, y + 24.5, F_DESC, colour);
		}
	}

	/** A plain outlined button. Returns true on the frame it is pressed. */
	private boolean quiet(String id, String label, double x, double y, double w) {
		boolean over = over(x, y, w, 32);
		double lit = glow(id, over);
		p.fill(x, y, w, 32, 10, Ink.alpha(0xFFFFFFFF, 0.04 * lit));
		p.border(x, y, w, 32, 10, Ink.alpha(0xFFFFFFFF, 0.08 + 0.06 * lit), 1);
		p.textCentre(label, x + w / 2, y + 16, F_BUTTON, Ink.mix(Ink.TEXT_SOFT, Ink.TEXT, lit));
		if (take(over)) {
			commitEdit();
			click.run();
			return true;
		}
		return false;
	}

	/** Breaks text at spaces into at most {@code most} lines; the last is cut with an ellipsis if need be. */
	private List<String> wrap(String text, Font font, double width, int most) {
		List<String> lines = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		String[] words = text.split(" ");
		for (int i = 0; i < words.length; i++) {
			String candidate = line.length() == 0 ? words[i] : line + " " + words[i];
			if (line.length() > 0 && p.width(candidate, font) > width) {
				if (lines.size() == most - 1) {
					// Out of lines: the rest goes on this one and is cut to fit.
					StringBuilder rest = new StringBuilder(line);
					for (int j = i; j < words.length; j++) {
						rest.append(' ').append(words[j]);
					}
					lines.add(p.fit(rest.toString(), font, width));
					return lines;
				}
				lines.add(line.toString());
				line = new StringBuilder(words[i]);
			} else {
				line = new StringBuilder(candidate);
			}
		}
		if (line.length() > 0) {
			lines.add(line.toString());
		}
		return lines;
	}
}
