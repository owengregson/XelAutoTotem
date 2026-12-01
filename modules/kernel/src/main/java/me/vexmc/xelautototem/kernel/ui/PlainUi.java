package me.vexmc.xelautototem.kernel.ui;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import me.vexmc.xelautototem.kernel.config.Labeled;
import me.vexmc.xelautototem.kernel.config.Option;
import me.vexmc.xelautototem.kernel.config.Options;
import me.vexmc.xelautototem.kernel.config.Preset;
import me.vexmc.xelautototem.kernel.config.Section;
import me.vexmc.xelautototem.kernel.config.Settings;
import me.vexmc.xelautototem.kernel.config.SettingsStore;
import me.vexmc.xelautototem.kernel.engine.EngineStats;
import me.vexmc.xelautototem.kernel.engine.TotemEngine;
import me.vexmc.xelautototem.kernel.port.Canvas;
import me.vexmc.xelautototem.kernel.util.Maths;

/**
 * The settings screen in its plain form: flat rectangles and the game's own
 * font, drawn with nothing but {@link Canvas#fill} and {@link Canvas#text}.
 *
 * {@link ConfigUi} shows this one only where the painted screen cannot run,
 * which is on a Java runtime without the desktop graphics classes or behind a
 * canvas that cannot show pictures. It lists every option straight from
 * {@link Options}, so it never falls behind.
 *
 * It works in immediate mode: every frame the whole screen is laid out, drawn
 * and tested against the input in one pass. The only state kept between
 * frames is what the player is in the middle of (which tab, how far it is
 * scrolled, which slider is held).
 */
final class PlainUi implements ConfigUi.Screen {
	private static final int HEADER = 24;
	private static final int TABS = 15;
	private static final int FOOTER = 22;
	private static final int ROW = 20;
	private static final int PAD = 8;

	private final SettingsStore store;
	private final TotemEngine engine;
	private final String version;
	private final Runnable click;
	private final PathPreview preview = new PathPreview();
	private final Map<Section, Integer> scroll = new EnumMap<>(Section.class);

	private Section tab = Section.GENERAL;
	private int frames;
	private Option<?> held;
	private Option<?> hovered;
	private boolean closeRequested;
	private int doneX;
	private int doneY;

	PlainUi(SettingsStore store, TotemEngine engine, String version, Runnable click) {
		this.store = store;
		this.engine = engine;
		this.version = version;
		this.click = click;
	}

	@Override
	public void selectTab(Section section) {
		this.tab = section;
	}

	@Override
	public Section tab() {
		return tab;
	}

	@Override
	public int doneButtonX() {
		return doneX;
	}

	@Override
	public int doneButtonY() {
		return doneY;
	}

	@Override
	public boolean closeRequested() {
		return closeRequested;
	}

	// ---- frame -------------------------------------------------------------------

	@Override
	public void render(Canvas c, UiInput in, double nowMs) {
		Settings settings = store.get();
		int screenW = c.width();
		int screenH = c.height();
		c.fill(0, 0, screenW, screenH, Theme.SCRIM);

		int w = Math.min(screenW - 12, 470);
		int h = Math.min(screenH - 12, 300);
		int x = (screenW - w) / 2;
		int y = (screenH - h) / 2;

		c.fill(x - 1, y - 1, w + 2, h + 2, Theme.PANEL_EDGE);
		c.fill(x, y, w, h, Theme.PANEL);

		if (!in.down) {
			held = null;
		}
		hovered = null;

		header(c, in, x, y, w, settings);
		tabs(c, in, x, y + HEADER, w);

		int bodyY = y + HEADER + TABS + 1;
		int bodyH = h - HEADER - TABS - 1 - FOOTER;
		boolean wide = w >= 390;
		int sideW = wide ? Math.min(160, w * 36 / 100) : 0;
		int stripH = wide ? 0 : 2 * c.lineHeight() + 6;
		int listW = w - sideW;
		int listH = bodyH - stripH;

		options(c, in, x, bodyY, listW, listH, settings);

		if (wide) {
			c.fill(x + listW, bodyY, 1, bodyH, Theme.DIVIDER);
			side(c, x + listW + 1, bodyY, sideW - 1, bodyH, settings, nowMs);
		} else {
			c.fill(x, bodyY + listH, w, 1, Theme.DIVIDER);
			strip(c, x, bodyY + listH + 1, w, stripH - 1, settings);
		}

		footer(c, in, x, y + h - FOOTER, w, settings);
		in.endFrame();
		frames++;
	}

	// ---- header: title and presets -------------------------------------------------

	private void header(Canvas c, UiInput in, int x, int y, int w, Settings settings) {
		TotemIcon.draw(c, x + PAD - 2, y + 4);
		int titleX = x + PAD + 18;
		c.text("XelAutoTotem", titleX, y + 4, Theme.TEXT, false);
		c.text("v" + version, titleX, y + 4 + c.lineHeight(), Theme.TEXT_OFF, false);

		Preset active = Preset.of(settings);
		int right = x + w - PAD;
		Preset[] presets = Preset.values();
		for (int i = presets.length - 1; i >= 0; i--) {
			Preset preset = presets[i];
			int bw = c.textWidth(preset.label()) + 10;
			int bx = right - bw;
			boolean over = in.over(bx, y + 5, bw, 14);
			boolean isActive = preset == active;
			c.fill(bx, y + 5, bw, 14, isActive ? Theme.ACCENT : over ? Theme.BUTTON_HOVER : Theme.BUTTON);
			c.text(preset.label(), bx + 5, y + 8, isActive ? 0xFF14110A : Theme.TEXT, false);
			if (over) {
				hoveredPreset = preset;
				if (in.pressed) {
					in.pressed = false;
					store.set(preset.apply(settings));
					click.run();
				}
			}
			right = bx - 3;
		}
		String caption = active == null ? "Custom" : "Preset";
		c.text(caption, right - c.textWidth(caption) - 3, y + 8, Theme.TEXT_OFF, false);
		c.fill(x, y + HEADER - 1, w, 1, Theme.DIVIDER);
	}

	private Preset hoveredPreset;

	// ---- tabs ------------------------------------------------------------------------

	private void tabs(Canvas c, UiInput in, int x, int y, int w) {
		Section[] sections = Section.values();
		int natural = 0;
		for (Section section : sections) {
			natural += c.textWidth(section.title()) + 12;
		}
		boolean fits = natural <= w - 2 * PAD + 12;
		int cursor = x + PAD - 6;
		int even = (w - 4) / sections.length;
		for (int i = 0; i < sections.length; i++) {
			Section section = sections[i];
			int tw = fits ? c.textWidth(section.title()) + 12 : even;
			int tx = fits ? cursor : x + 2 + i * even;
			boolean over = in.over(tx, y, tw, TABS);
			boolean current = section == tab;
			c.clip(tx, y, tw, TABS);
			int textX = fits ? tx + 6 : tx + Math.max(1, (tw - c.textWidth(section.title())) / 2);
			c.text(section.title(), textX, y + 3, current ? Theme.ACCENT : over ? Theme.TEXT : Theme.TEXT_SOFT, false);
			c.unclip();
			if (current) {
				c.fill(tx + 3, y + TABS - 2, tw - 6, 1, Theme.ACCENT);
			}
			if (over && in.pressed && !current) {
				in.pressed = false;
				tab = section;
				click.run();
			}
			cursor += tw;
		}
		c.fill(x, y + TABS, w, 1, Theme.DIVIDER);
	}

	// ---- the option list ----------------------------------------------------------------

	private void options(Canvas c, UiInput in, int x, int y, int w, int h, Settings settings) {
		List<Option<?>> options = Options.in(tab);
		List<String> blurb = wrap(c, tab.blurb(), w - 2 * PAD - 4);
		int blurbH = blurb.size() * c.lineHeight() + 8;
		int contentH = blurbH + options.size() * ROW + 4;

		int maxScroll = Math.max(0, contentH - h);
		int offset = scroll.getOrDefault(tab, 0);
		if (in.over(x, y, w, h) && in.scroll != 0) {
			offset -= (int) Math.round(in.scroll * ROW);
		}
		offset = Maths.clamp(offset, 0, maxScroll);
		scroll.put(tab, offset);

		c.clip(x, y, w, h);
		int top = y - offset;
		for (int i = 0; i < blurb.size(); i++) {
			c.text(blurb.get(i), x + PAD, top + 5 + i * c.lineHeight(), Theme.TEXT_SOFT, false);
		}
		boolean mouseInList = in.over(x, y, w, h);
		int rowY = top + blurbH;
		int controlW = Maths.clamp(w * 46 / 100, 96, 134);
		for (Option<?> option : options) {
			if (rowY + ROW > y && rowY < y + h) {
				boolean over = mouseInList && in.over(x, rowY, w - 4, ROW) && held == null;
				if (over || held == option) {
					hovered = option;
					c.fill(x + 2, rowY, w - 6, ROW, Theme.ROW_HOVER);
				}
				row(c, in, option, x + PAD, rowY, w - 2 * PAD - 4, controlW, settings, mouseInList || held == option);
			}
			rowY += ROW;
		}
		c.unclip();

		if (maxScroll > 0) {
			int barH = Math.max(12, h * h / contentH);
			int barY = y + (h - barH) * offset / maxScroll;
			c.fill(x + w - 3, y, 2, h, Theme.TRACK_OFF);
			c.fill(x + w - 3, barY, 2, barH, Theme.TEXT_OFF);
		}
	}

	private void row(Canvas c, UiInput in, Option<?> option, int x, int y, int w, int controlW, Settings settings,
			boolean interactive) {
		boolean relevant = option.relevant(settings);
		int labelW = w - controlW - 6;
		if (!settings.isDefault(option)) {
			c.fill(x - 5, y + ROW / 2 - 1, 2, 2, Theme.ACCENT);
		}
		c.clip(x, y, labelW, ROW);
		c.text(option.label(), x, y + (ROW - c.lineHeight()) / 2 + 1, relevant ? Theme.TEXT : Theme.TEXT_OFF, false);
		c.unclip();

		int cx = x + w - controlW;
		if (option instanceof Option.Toggle) {
			toggle(c, in, (Option.Toggle) option, cx, y, controlW, settings, relevant, interactive);
		} else if (option instanceof Option.Number) {
			number(c, in, (Option.Number) option, cx, y, controlW, settings, relevant, interactive);
		} else if (option instanceof Option.Choice) {
			choice(c, in, (Option.Choice<?>) option, cx, y, controlW, settings, relevant, interactive);
		} else if (option instanceof Option.Slots) {
			slots(c, in, (Option.Slots) option, cx, y, controlW, settings, relevant, interactive);
		}
	}

	private void toggle(Canvas c, UiInput in, Option.Toggle option, int x, int y, int w, Settings settings,
			boolean relevant, boolean interactive) {
		boolean on = settings.get(option);
		int pillW = 20;
		int px = x + w - pillW;
		int py = y + (ROW - 10) / 2;
		String state = on ? "On" : "Off";
		c.text(state, px - c.textWidth(state) - 5, y + (ROW - c.lineHeight()) / 2 + 1,
				relevant ? Theme.TEXT_SOFT : Theme.TEXT_OFF, false);
		int fill = !on ? Theme.TRACK : relevant ? Theme.ACCENT : Theme.ACCENT_DIM;
		c.fill(px, py, pillW, 10, fill);
		c.fill(on ? px + pillW - 9 : px + 1, py + 1, 8, 8, relevant ? Theme.KNOB : Theme.TEXT_SOFT);
		if (interactive && in.pressed && in.over(x, y, w, ROW)) {
			in.pressed = false;
			store.set(settings.with(option, !on));
			click.run();
		}
	}

	private void number(Canvas c, UiInput in, Option.Number option, int x, int y, int w, Settings settings,
			boolean relevant, boolean interactive) {
		int value = settings.get(option);
		int trackW = Math.max(40, w - 58);
		int ty = y + ROW / 2 - 1;
		double position = Maths.inverseLerp(option.min(), option.max(), value);
		c.fill(x, ty, trackW, 3, Theme.TRACK);
		c.fill(x, ty, (int) Math.round(position * trackW), 3, relevant ? Theme.ACCENT : Theme.ACCENT_DIM);
		int knobX = x + (int) Math.round(position * (trackW - 3));
		c.fill(knobX, ty - 3, 3, 9, relevant ? Theme.KNOB : Theme.TEXT_SOFT);
		String text = option.display(value);
		c.text(text, x + w - c.textWidth(text), y + (ROW - c.lineHeight()) / 2 + 1,
				relevant ? Theme.TEXT_SOFT : Theme.TEXT_OFF, false);

		if (interactive && in.pressed && in.over(x - 2, y, trackW + 4, ROW)) {
			in.pressed = false;
			held = option;
		}
		if (held == option) {
			double fraction = Maths.clamp((in.mouseX - x) / (double) trackW, 0, 1);
			int wanted = (int) Math.round(option.min() + fraction * (option.max() - option.min()));
			store.set(settings.with(option, wanted));
		} else if (hovered == option && in.key != UiInput.KEY_NONE) {
			int direction = in.key == UiInput.KEY_LEFT ? -1 : in.key == UiInput.KEY_RIGHT ? 1 : 0;
			if (direction != 0) {
				store.set(settings.with(option, value + direction * option.step()));
			}
		}
	}

	private <E extends Enum<E> & Labeled> void choice(Canvas c, UiInput in, Option.Choice<E> option, int x, int y,
			int w, Settings settings, boolean relevant, boolean interactive) {
		E value = settings.get(option);
		boolean over = interactive && in.over(x, y + 3, w, ROW - 6);
		c.fill(x, y + 3, w, ROW - 6, over ? Theme.BUTTON_HOVER : Theme.BUTTON);
		int textY = y + (ROW - c.lineHeight()) / 2 + 1;
		c.text("<", x + 4, textY, Theme.TEXT_OFF, false);
		c.text(">", x + w - 4 - c.textWidth(">"), textY, Theme.TEXT_OFF, false);
		String label = value.label();
		c.clip(x + 10, y, w - 20, ROW);
		c.text(label, x + Math.max(10, (w - c.textWidth(label)) / 2), textY, relevant ? Theme.TEXT : Theme.TEXT_OFF, false);
		c.unclip();
		if (over && (in.pressed || in.rightPressed)) {
			// Left half or right click steps back; right half steps forward.
			boolean back = in.rightPressed || in.mouseX < x + w / 3;
			in.pressed = false;
			in.rightPressed = false;
			store.set(settings.with(option, option.next(value, back ? -1 : 1)));
			click.run();
		}
	}

	private void slots(Canvas c, UiInput in, Option.Slots option, int x, int y, int w, Settings settings,
			boolean relevant, boolean interactive) {
		int mask = settings.get(option);
		int box = Math.min(12, (w + 1) / 9 - 1);
		int total = 9 * (box + 1) - 1;
		int sx = x + w - total;
		int sy = y + (ROW - box) / 2;
		for (int slot = 0; slot < 9; slot++) {
			int bx = sx + slot * (box + 1);
			boolean on = (mask & (1 << slot)) != 0;
			boolean over = interactive && in.over(bx, sy, box, box);
			int fill = on ? (relevant ? Theme.ACCENT : Theme.ACCENT_DIM) : over ? Theme.BUTTON_HOVER : Theme.TRACK;
			c.fill(bx, sy, box, box, fill);
			String digit = String.valueOf(slot + 1);
			c.text(digit, bx + (box - c.textWidth(digit) + 1) / 2, sy + (box - c.lineHeight()) / 2 + 1,
					on ? 0xFF14110A : Theme.TEXT_OFF, false);
			if (over && in.pressed) {
				in.pressed = false;
				store.set(settings.with(option, mask ^ (1 << slot)));
				click.run();
			}
		}
	}

	// ---- the side pane: help, live status, preview ------------------------------------------

	private void side(Canvas c, int x, int y, int w, int h, Settings settings, double nowMs) {
		int previewH = tab == Section.MOUSE ? Math.min(92, h / 2) : 0;
		int textH = h - previewH;
		c.clip(x, y, w, textH);
		describe(c, x + PAD, y + 6, w - 2 * PAD, settings);
		c.unclip();
		if (previewH > 0) {
			c.fill(x, y + textH, w, 1, Theme.DIVIDER);
			preview.render(c, x + 2, y + textH + 2, w - 4, previewH - 3, settings, nowMs);
		}
	}

	/** The narrow-window replacement for the side pane: two lines of help under the list. */
	private void strip(Canvas c, int x, int y, int w, int h, Settings settings) {
		String text = hovered != null ? hovered.description()
				: hoveredPreset != null ? hoveredPreset.hint() : tab.blurb();
		List<String> lines = wrap(c, text, w - 2 * PAD);
		c.clip(x, y, w, h);
		for (int i = 0; i < Math.min(2, lines.size()); i++) {
			c.text(lines.get(i), x + PAD, y + 2 + i * c.lineHeight(), Theme.TEXT_SOFT, false);
		}
		c.unclip();
		hoveredPreset = null;
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private void describe(Canvas c, int x, int y, int w, Settings settings) {
		int line = c.lineHeight();
		if (hovered != null) {
			Option option = hovered;
			y = paragraph(c, option.label(), x, y, w, Theme.ACCENT) + 3;
			y = paragraph(c, option.description(), x, y, w, Theme.TEXT_SOFT) + 5;
			Object value = settings.get(option);
			if (value instanceof Labeled) {
				y = paragraph(c, ((Labeled) value).label() + ": " + ((Labeled) value).hint(), x, y, w, Theme.TEXT) + 5;
			}
			if (!settings.isDefault(option)) {
				y = paragraph(c, "Default: " + option.display(option.fallback()), x, y, w, Theme.TEXT_OFF) + 3;
			}
			if (!option.relevant(settings)) {
				y = paragraph(c, "Has no effect with the current settings.", x, y, w, Theme.WARN) + 3;
			}
			if (option instanceof Option.Number) {
				paragraph(c, "Arrow keys adjust by one step.", x, y, w, Theme.TEXT_OFF);
			}
			hoveredPreset = null;
			return;
		}
		if (hoveredPreset != null) {
			y = paragraph(c, hoveredPreset.label() + " preset", x, y, w, Theme.ACCENT) + 3;
			y = paragraph(c, hoveredPreset.hint(), x, y, w, Theme.TEXT_SOFT) + 5;
			paragraph(c, "Sets method, timing and mouse options. Triggers, hotbar and display are left alone.", x, y, w,
					Theme.TEXT_OFF);
			hoveredPreset = null;
			return;
		}

		// Nothing under the mouse: show what the mod is doing.
		c.text("Right now", x, y, Theme.ACCENT, false);
		y += line + 3;
		y = fact(c, "State", stateText(), x, y, w, stateColour());
		y = fact(c, "Totems", engine.totems() + " (" + engine.hotbarTotems() + " on hotbar)", x, y, w, Theme.TEXT);
		EngineStats stats = engine.stats();
		y = fact(c, "Pops", String.valueOf(stats.pops()), x, y, w, Theme.TEXT);
		y = fact(c, "Refills", String.valueOf(stats.refills()), x, y, w, Theme.TEXT);
		if (stats.refills() > 0) {
			y = fact(c, "Last", Math.round(stats.lastRefillMillis()) + " ms", x, y, w, Theme.TEXT);
			y = fact(c, "Average", Math.round(stats.averageRefillMillis()) + " ms", x, y, w, Theme.TEXT);
		}
		y += 4;
		paragraph(c, "Point at an option to read what it does.", x, y, w, Theme.TEXT_OFF);
	}

	private String stateText() {
		switch (engine.phase()) {
			case OFF:
				return store.get().get(Options.ENABLED) ? "Standing by" : "Disabled";
			case IDLE:
				return "Ready";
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
				return Theme.LIVE;
			case REACTING:
			case WAITING:
			case CONFIRMING:
				return Theme.WARN;
			case ACTING:
				return Theme.ACCENT;
			case GAVE_UP:
				return Theme.BAD;
			case OFF:
			default:
				return Theme.TEXT_SOFT;
		}
	}

	private static int fact(Canvas c, String name, String value, int x, int y, int w, int colour) {
		c.text(name, x, y, Theme.TEXT_SOFT, false);
		c.text(value, x + w - c.textWidth(value), y, colour, false);
		return y + c.lineHeight() + 2;
	}

	// ---- footer --------------------------------------------------------------------------------

	private void footer(Canvas c, UiInput in, int x, int y, int w, Settings settings) {
		c.fill(x, y, w, 1, Theme.DIVIDER);
		int by = y + 4;
		int cursor = x + PAD;
		if (button(c, in, cursor, by, "Reset tab", false)) {
			Settings next = settings;
			for (Option<?> option : Options.in(tab)) {
				next = next.reset(option);
			}
			store.set(next);
		}
		cursor += c.textWidth("Reset tab") + 14;
		if (button(c, in, cursor, by, "Reset all", false)) {
			store.set(Settings.defaults());
		}
		int doneW = c.textWidth("Done") + 22;
		doneX = x + w - PAD - doneW + doneW / 2;
		doneY = by + 7;
		if (button(c, in, x + w - PAD - doneW, by, doneW, "Done", true)) {
			closeRequested = true;
		}
	}

	private boolean button(Canvas c, UiInput in, int x, int y, String label, boolean primary) {
		return button(c, in, x, y, c.textWidth(label) + 10, label, primary);
	}

	private boolean button(Canvas c, UiInput in, int x, int y, int w, String label, boolean primary) {
		boolean over = in.over(x, y, w, 14);
		int fill = primary ? (over ? Theme.KNOB : Theme.ACCENT) : over ? Theme.BUTTON_HOVER : Theme.BUTTON;
		c.fill(x, y, w, 14, fill);
		c.text(label, x + (w - c.textWidth(label)) / 2, y + 3, primary ? 0xFF14110A : Theme.TEXT, false);
		if (over && in.pressed) {
			in.pressed = false;
			click.run();
			return true;
		}
		return false;
	}

	// ---- text ------------------------------------------------------------------------------------

	private static int paragraph(Canvas c, String text, int x, int y, int w, int colour) {
		for (String line : wrap(c, text, w)) {
			c.text(line, x, y, colour, false);
			y += c.lineHeight();
		}
		return y;
	}

	/** Breaks text into lines no wider than {@code width}, at spaces. */
	static List<String> wrap(Canvas c, String text, int width) {
		List<String> lines = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			String candidate = line.length() == 0 ? word : line + " " + word;
			if (line.length() > 0 && c.textWidth(candidate) > width) {
				lines.add(line.toString());
				line = new StringBuilder(word);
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
