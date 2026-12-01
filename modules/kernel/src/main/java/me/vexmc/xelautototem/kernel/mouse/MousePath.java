package me.vexmc.xelautototem.kernel.mouse;

import java.util.ArrayList;
import java.util.List;

import me.vexmc.xelautototem.kernel.util.Maths;
import me.vexmc.xelautototem.kernel.util.Vec2;

/**
 * A planned cursor movement: where the cursor should be at any moment between
 * the start and the end of the movement.
 *
 * The path is a function of time, not a list of points, because the game
 * renders at whatever frame rate it manages. Each frame asks for the position
 * at "now", so the movement takes the same time and follows the same line at
 * 40 fps as at 400.
 *
 * It is made of submovements played one after another. Aimed hand movements
 * are not one smooth glide: a fast first movement covers most of the distance
 * and lands roughly on target, then one or more short corrections finish the
 * job. Each submovement is a cubic Bezier curve travelled with a bell-shaped
 * speed profile; a hold is a submovement that goes nowhere.
 */
public final class MousePath {
	private final List<Segment> segments;
	private final double duration;
	private final Vec2 start;
	private final Vec2 end;
	private final Tremor tremor;

	MousePath(Vec2 start, List<Segment> segments, Tremor tremor) {
		this.start = start;
		this.segments = segments;
		this.tremor = tremor;
		double total = 0;
		Vec2 last = start;
		for (Segment segment : segments) {
			total += segment.duration;
			last = segment.p3;
		}
		this.duration = total;
		this.end = last;
	}

	/** Total time of the movement in milliseconds. Zero for a jump or when already on target. */
	public double duration() {
		return duration;
	}

	public Vec2 start() {
		return start;
	}

	/** The point the movement comes to rest on. Always inside the target. */
	public Vec2 end() {
		return end;
	}

	/** Number of submovements that actually travel, for diagnostics and tests. */
	public int submovements() {
		int count = 0;
		for (Segment segment : segments) {
			if (!segment.hold) {
				count++;
			}
		}
		return count;
	}

	/** Cursor position {@code elapsedMs} after the movement began. Clamped to the path's ends. */
	public Vec2 at(double elapsedMs) {
		if (duration <= 0) {
			// A jump (or a path that goes nowhere) is at its end from the outset.
			return end;
		}
		if (elapsedMs <= 0) {
			return start;
		}
		if (elapsedMs >= duration) {
			return end;
		}
		double t = elapsedMs;
		for (Segment segment : segments) {
			if (t <= segment.duration) {
				Vec2 base = segment.at(t);
				return tremor == null ? base : base.plus(tremor.at(elapsedMs, duration));
			}
			t -= segment.duration;
		}
		return end;
	}

	/** {@code count} evenly timed samples from start to end inclusive. */
	public List<Vec2> sample(int count) {
		List<Vec2> points = new ArrayList<>(count);
		for (int i = 0; i < count; i++) {
			points.add(at(duration * i / Math.max(1, count - 1)));
		}
		return points;
	}

	// ---- building blocks -----------------------------------------------------

	static final class Segment {
		final Vec2 p0;
		final Vec2 p1;
		final Vec2 p2;
		final Vec2 p3;
		final double duration;
		/** Above 1 the speed peaks before the midpoint and the approach is longer than the launch. */
		final double asymmetry;
		final boolean hold;

		private Segment(Vec2 p0, Vec2 p1, Vec2 p2, Vec2 p3, double duration, double asymmetry, boolean hold) {
			this.p0 = p0;
			this.p1 = p1;
			this.p2 = p2;
			this.p3 = p3;
			this.duration = duration;
			this.asymmetry = asymmetry;
			this.hold = hold;
		}

		static Segment move(Vec2 p0, Vec2 p1, Vec2 p2, Vec2 p3, double duration, double asymmetry) {
			return new Segment(p0, p1, p2, p3, Math.max(0, duration), asymmetry, false);
		}

		static Segment hold(Vec2 at, double duration) {
			return new Segment(at, at, at, at, Math.max(0, duration), 1, true);
		}

		Vec2 at(double t) {
			if (hold || duration <= 0) {
				return p3;
			}
			double progress = progress(Maths.clamp(t / duration, 0, 1), asymmetry);
			return bezier(progress);
		}

		private Vec2 bezier(double u) {
			double v = 1 - u;
			double a = v * v * v;
			double b = 3 * v * v * u;
			double c = 3 * v * u * u;
			double d = u * u * u;
			return new Vec2(
					a * p0.x() + b * p1.x() + c * p2.x() + d * p3.x(),
					a * p0.y() + b * p1.y() + c * p2.y() + d * p3.y());
		}
	}

	/**
	 * Fraction of the distance covered after a fraction {@code tau} of the time.
	 *
	 * The base is the minimum-jerk profile 10t^3 - 15t^4 + 6t^5: the smoothest
	 * way to get from rest to rest, and a close match for unhurried reaching.
	 * Real aimed movements peak a little early and spend longer homing in, so
	 * time is first bent by 1 - (1 - tau)^k. Both ends still start and finish
	 * at zero speed.
	 */
	static double progress(double tau, double asymmetry) {
		double warped = asymmetry == 1 ? tau : 1 - Math.pow(1 - tau, asymmetry);
		return warped * warped * warped * (10 + warped * (-15 + 6 * warped));
	}

	/**
	 * Physiological tremor and slow drift, as a handful of sine waves.
	 *
	 * It is scaled by an envelope that is zero at both ends of the path, so the
	 * cursor leaves from and arrives at exact points whatever the wobble does
	 * in between.
	 */
	static final class Tremor {
		private final double[] frequencyHz;
		private final double[] amplitudeX;
		private final double[] amplitudeY;
		private final double[] phaseX;
		private final double[] phaseY;

		Tremor(double[] frequencyHz, double[] amplitudeX, double[] amplitudeY, double[] phaseX, double[] phaseY) {
			this.frequencyHz = frequencyHz;
			this.amplitudeX = amplitudeX;
			this.amplitudeY = amplitudeY;
			this.phaseX = phaseX;
			this.phaseY = phaseY;
		}

		Vec2 at(double elapsedMs, double totalMs) {
			if (totalMs <= 0) {
				return Vec2.ZERO;
			}
			double envelope = Math.pow(Math.sin(Math.PI * Maths.clamp(elapsedMs / totalMs, 0, 1)), 0.8);
			double seconds = elapsedMs / 1000.0;
			double x = 0;
			double y = 0;
			for (int i = 0; i < frequencyHz.length; i++) {
				double angle = 2 * Math.PI * frequencyHz[i] * seconds;
				x += amplitudeX[i] * Math.sin(angle + phaseX[i]);
				y += amplitudeY[i] * Math.sin(angle + phaseY[i]);
			}
			return new Vec2(x * envelope, y * envelope);
		}
	}
}
