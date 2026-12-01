package me.vexmc.xelautototem.kernel.ui;

import java.util.List;

import me.vexmc.xelautototem.kernel.config.Choices.HudAnchor;
import me.vexmc.xelautototem.kernel.config.Options;
import me.vexmc.xelautototem.kernel.config.Settings;
import me.vexmc.xelautototem.kernel.engine.TotemEngine;
import me.vexmc.xelautototem.kernel.engine.TotemEngine.Phase;
import me.vexmc.xelautototem.kernel.port.Canvas;

/**
 * The in-game overlay: a totem icon with the number carried, a small marker
 * while the mod is waiting or working, and optionally the debug trace.
 */
public final class Hud {
	private static final int ICON = 16;
	private static final int MARGIN = 4;
	/** Half the width of the vanilla hotbar. */
	private static final int HOTBAR_HALF = 91;

	private Hud() {
	}

	public static void render(Canvas c, TotemEngine engine, Settings settings) {
		if (engine.phase() == Phase.OFF && !settings.get(Options.DEBUG)) {
			return;
		}
		if (settings.get(Options.HUD) && engine.phase() != Phase.OFF) {
			counter(c, engine, settings);
		}
		if (settings.get(Options.DEBUG)) {
			debug(c, engine);
		}
	}

	private static void counter(Canvas c, TotemEngine engine, Settings settings) {
		int count = engine.totems();
		String text = String.valueOf(count);
		boolean marker = settings.get(Options.HUD_ACTIVITY) && markerColour(engine.phase()) != 0;
		int width = ICON + 1 + c.textWidth(text) + (marker ? 6 : 0);
		int height = ICON;

		HudAnchor anchor = settings.get(Options.HUD_ANCHOR);
		int w = c.width();
		int h = c.height();
		int x;
		int y;
		switch (anchor) {
			case HOTBAR_LEFT:
				// Clear of the off-hand slot, which sits 29 px left of the hotbar.
				x = w / 2 - HOTBAR_HALF - 29 - 6 - width;
				y = h - 19;
				break;
			case TOP_LEFT:
				x = MARGIN;
				y = MARGIN;
				break;
			case TOP_RIGHT:
				x = w - MARGIN - width;
				y = MARGIN;
				break;
			case BOTTOM_LEFT:
				x = MARGIN;
				y = h - MARGIN - height;
				break;
			case BOTTOM_RIGHT:
				x = w - MARGIN - width;
				y = h - MARGIN - height;
				break;
			case CROSSHAIR:
				x = (w - width) / 2;
				y = h / 2 + 12;
				break;
			case HOTBAR_RIGHT:
			default:
				x = w / 2 + HOTBAR_HALF + 8;
				y = h - 19;
				break;
		}

		int low = settings.get(Options.HUD_LOW);
		int colour = count == 0 ? Theme.TEXT_OFF : low > 0 && count <= low ? Theme.BAD : Theme.TEXT;
		TotemIcon.draw(c, x, y);
		c.text(text, x + ICON + 1, y + (ICON - c.lineHeight()) / 2 + 1, colour, true);
		if (marker) {
			int mx = x + width - 4;
			int my = y + ICON / 2 - 2;
			c.fill(mx - 1, my - 1, 5, 5, 0xA0000000);
			c.fill(mx, my, 3, 3, markerColour(engine.phase()));
		}
	}

	/** Colour of the activity marker for a phase, or 0 for none. */
	private static int markerColour(Phase phase) {
		switch (phase) {
			case REACTING:
			case WAITING:
			case CONFIRMING:
				return Theme.WARN;
			case ACTING:
				return Theme.LIVE;
			case GAVE_UP:
				return Theme.BAD;
			default:
				return 0;
		}
	}

	private static void debug(Canvas c, TotemEngine engine) {
		int x = MARGIN;
		int y = MARGIN + 22;
		int line = c.lineHeight() + 1;
		String head = "XAT " + engine.phase()
				+ (engine.goal() != null ? " / " + engine.goal().label() : "")
				+ (engine.detail().isEmpty() ? "" : " / " + engine.detail())
				+ (engine.danger() ? " / DANGER" : "");
		c.fill(x - 2, y - 2, c.textWidth(head) + 4, line + 2, 0x90000000);
		c.text(head, x, y, Theme.ACCENT, false);
		y += line + 2;
		List<String> trace = engine.trace();
		int from = Math.max(0, trace.size() - 8);
		for (int i = from; i < trace.size(); i++) {
			String entry = trace.get(i);
			c.fill(x - 2, y - 1, c.textWidth(entry) + 4, line, 0x70000000);
			c.text(entry, x, y, Theme.TEXT_SOFT, false);
			y += line;
		}
	}
}
