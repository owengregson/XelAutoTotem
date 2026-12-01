package me.vexmc.xelautototem.kernel.mouse;

import me.vexmc.xelautototem.kernel.config.Choices.MouseStyle;
import me.vexmc.xelautototem.kernel.config.Options;
import me.vexmc.xelautototem.kernel.config.Settings;

/**
 * The mouse settings as the planner wants them: plain multipliers and
 * probabilities instead of percentages.
 *
 * @param style     kind of path
 * @param speed     1.0 is the reference hand; 2.0 covers the same distance in half the time
 * @param curve     1.0 is a natural arc; 0 is a straight line
 * @param tremor    1.0 is a natural amount of wobble; 0 is none
 * @param overshoot probability that a long movement runs past its target
 * @param scatter   0 lands dead centre, 1 uses most of the slot
 */
public record MouseProfile(MouseStyle style, double speed, double curve, double tremor, double overshoot,
		double scatter) {

	public static MouseProfile from(Settings settings) {
		return new MouseProfile(
				settings.get(Options.MOUSE_STYLE),
				settings.get(Options.MOUSE_SPEED) / 100.0,
				settings.get(Options.MOUSE_CURVE) / 100.0,
				settings.get(Options.MOUSE_TREMOR) / 100.0,
				settings.get(Options.MOUSE_OVERSHOOT) / 100.0,
				settings.get(Options.MOUSE_SCATTER) / 100.0);
	}
}
