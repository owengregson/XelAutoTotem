package me.vexmc.xelautototem.kernel.ui.card;

import java.util.HashMap;
import java.util.Map;

/**
 * Keeps every moving part of the screen moving smoothly.
 *
 * The screen is redrawn from scratch each frame, so nothing on it has a
 * position of its own to animate. Instead each thing that can change (how far
 * a switch is thrown, how lit a row is, where the tab marker sits) asks for
 * its value by name and says where it wants to be. The value kept here chases
 * that target a little further every frame.
 *
 * The chase is exponential: each frame covers a fixed share of what is left,
 * scaled by the time since the last frame. That makes it independent of frame
 * rate, and it can be re-aimed mid-flight without a jump, which a timed
 * tween cannot.
 */
final class Motion {
	private final Map<Object, double[]> values = new HashMap<>();
	private double deltaMs = 16;

	/** Tells the registry how long the last frame took. Call once at the start of a frame. */
	void frame(double deltaMs) {
		// A long pause (the window was hidden, the game hitched) must not turn
		// into one huge step that makes everything arrive at once.
		this.deltaMs = Math.max(0, Math.min(deltaMs, 100));
	}

	double deltaMs() {
		return deltaMs;
	}

	/**
	 * The current value of {@code key}, moved toward {@code target}.
	 *
	 * @param halfLifeMs how long it takes to cover half the remaining distance
	 */
	double to(Object key, double target, double halfLifeMs) {
		double[] slot = values.get(key);
		if (slot == null) {
			// First sight of this key: it starts where it wants to be, so that
			// a screen does not open with everything sliding into place.
			values.put(key, new double[] {target});
			return target;
		}
		double share = 1 - Math.pow(0.5, deltaMs / halfLifeMs);
		slot[0] += (target - slot[0]) * share;
		if (Math.abs(target - slot[0]) < 0.0005) {
			slot[0] = target;
		}
		return slot[0];
	}

	/** Like {@link #to}, but a key seen for the first time starts at {@code from} and travels. */
	double from(Object key, double from, double target, double halfLifeMs) {
		if (!values.containsKey(key)) {
			values.put(key, new double[] {from});
		}
		return to(key, target, halfLifeMs);
	}

	/** Puts a value somewhere at once, for a deliberate jump. */
	void set(Object key, double value) {
		values.put(key, new double[] {value});
	}

	/** Forgets a value, so that it starts afresh the next time it is asked for. */
	void forget(Object key) {
		values.remove(key);
	}

	/** Slow start and slow stop, for values driven by a clock instead of a chase. */
	static double ease(double t) {
		t = Math.max(0, Math.min(1, t));
		return t * t * (3 - 2 * t);
	}

	/** Fast start and slow stop. */
	static double easeOut(double t) {
		t = Math.max(0, Math.min(1, t));
		double u = 1 - t;
		return 1 - u * u * u;
	}
}
