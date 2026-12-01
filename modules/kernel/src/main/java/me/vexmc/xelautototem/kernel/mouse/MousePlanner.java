package me.vexmc.xelautototem.kernel.mouse;

import java.util.ArrayList;
import java.util.List;

import me.vexmc.xelautototem.kernel.config.Choices.MouseStyle;
import me.vexmc.xelautototem.kernel.mouse.MousePath.Segment;
import me.vexmc.xelautototem.kernel.mouse.MousePath.Tremor;
import me.vexmc.xelautototem.kernel.util.Maths;
import me.vexmc.xelautototem.kernel.util.Rect;
import me.vexmc.xelautototem.kernel.util.Rng;
import me.vexmc.xelautototem.kernel.util.Vec2;

/**
 * Plans a cursor movement from where the cursor is onto an inventory slot.
 *
 * This is built for one job: pointing at a square slot of known size in a
 * grid, starting from wherever the cursor happens to be (the middle of the
 * window when the game has just opened the inventory). That narrowness is
 * what lets it be specific. The model follows what is known about aimed hand
 * movements:
 *
 * <ul>
 * <li><b>Where it lands.</b> Nobody clicks the mathematical centre. The aim
 * point is scattered around the centre and pulled a little toward the side the
 * hand arrives from, and it always stays clear of the slot's edge.</li>
 * <li><b>How long it takes.</b> Fitts's law: time grows with the logarithm of
 * distance over target size, so a far slot costs only a little more than a
 * near one and a large GUI scale makes every slot quicker to hit.</li>
 * <li><b>How it gets there.</b> A fast first movement that covers most of the
 * way and usually stops slightly short, sometimes past, followed by a brief
 * hesitation and a small correction. Short hops are a single movement.</li>
 * <li><b>The line it draws.</b> A gentle arc, not a ruler line, with the bend
 * drawn at random per movement, plus a little tremor that dies away as the
 * cursor settles.</li>
 * </ul>
 *
 * All distances are in the unit of the inputs (window pixels in the game).
 */
public final class MousePlanner {
	// Fitts's law: time = INTERCEPT + SLOPE * log2(distance / width + 1).
	// These describe a quick, practised mouse hand; the speed setting divides the result.
	private static final double FITTS_INTERCEPT_MS = 45;
	private static final double FITTS_SLOPE_MS = 82;
	/** Even the smallest deliberate adjustment takes about this long. */
	private static final double MIN_MOVE_MS = 55;

	private MousePlanner() {
	}

	/**
	 * @param start   current cursor position
	 * @param target  the slot to land on
	 * @param profile mouse settings
	 * @param rng     randomness for this movement
	 */
	public static MousePath plan(Vec2 start, Rect target, MouseProfile profile, Rng rng) {
		double width = Math.min(target.width(), target.height());
		Vec2 aim = aimPoint(start, target, width, profile.scatter(), rng);

		if (profile.style() == MouseStyle.INSTANT) {
			return new MousePath(start, List.of(Segment.move(aim, aim, aim, aim, 0, 1)), null);
		}

		double distance = start.distanceTo(aim);
		if (distance < 0.75) {
			// Already there. Nothing to draw.
			return new MousePath(start, List.of(), null);
		}

		double speed = Math.max(0.05, profile.speed());
		double total = fittsTime(distance, width) / speed;

		if (profile.style() == MouseStyle.LINEAR) {
			Vec2 third = Vec2.lerp(start, aim, 1 / 3.0);
			Vec2 twoThirds = Vec2.lerp(start, aim, 2 / 3.0);
			return new MousePath(start, List.of(Segment.move(start, third, twoThirds, aim, total, 1)), null);
		}

		// Person-to-person and try-to-try variation in how long the same reach takes.
		total *= Math.exp(rng.gaussian() * 0.10);

		Vec2 direction = aim.minus(start).normalized();
		Vec2 normal = direction.perpendicular();
		List<Segment> segments = new ArrayList<>(3);

		Vec2 firstStop = firstStop(aim, direction, normal, distance, width, target, profile, rng);
		boolean corrects = firstStop.distanceTo(aim) > 0.18 * width;

		if (!corrects) {
			segments.add(arc(start, aim, profile.curve(), total, rng.between(1.10, 1.35), rng));
		} else {
			double primary = total * rng.between(0.70, 0.82);
			segments.add(arc(start, firstStop, profile.curve(), primary, rng.between(1.12, 1.38), rng));
			// The hand all but stops while the eye catches up with where the cursor ended.
			segments.add(Segment.hold(firstStop, rng.between(10, 45) / Math.sqrt(speed)));
			double remaining = firstStop.distanceTo(aim);
			double correction = Math.max(MIN_MOVE_MS, fittsTime(remaining, width) * 0.8) / speed;
			segments.add(arc(firstStop, aim, profile.curve() * 0.5, correction, rng.between(1.0, 1.15), rng));
		}

		return new MousePath(start, segments, tremor(distance, width, profile.tremor(), rng));
	}

	/** Time in milliseconds a reference hand needs to cover {@code distance} onto a target {@code width} wide. */
	public static double fittsTime(double distance, double width) {
		double difficulty = Maths.log2(distance / Math.max(1, width) + 1);
		return Math.max(MIN_MOVE_MS, FITTS_INTERCEPT_MS + FITTS_SLOPE_MS * difficulty);
	}

	/**
	 * The point inside the slot the hand is going for.
	 *
	 * Scattered around the centre with a standard deviation of about a tenth of
	 * the slot at the default setting, shifted slightly toward the approach
	 * side (people stop as soon as they are safely on a target, they do not
	 * cross it), and confined to the inner part of the slot so that neither
	 * rounding nor a late wobble can put it on the border.
	 */
	static Vec2 aimPoint(Vec2 start, Rect target, double width, double scatter, Rng rng) {
		Vec2 centre = target.center();
		if (scatter <= 0) {
			return centre;
		}
		Vec2 approach = centre.minus(start).normalized();
		double deviation = scatter * width / 5.0;
		Vec2 aim = centre
				.minus(approach.times(scatter * width * 0.08))
				.plus(new Vec2(rng.gaussian() * deviation, rng.gaussian() * deviation));
		return target.inset(width * 0.16).clamp(aim);
	}

	/**
	 * Where the first, fast movement ends.
	 *
	 * Short reaches are accurate enough to end on the aim point. Longer ones
	 * mostly fall a little short, by an amount that grows with distance, and
	 * with the configured probability run past instead. An overshoot may leave
	 * the slot; an undershoot is kept on the near side of it.
	 */
	private static Vec2 firstStop(Vec2 aim, Vec2 direction, Vec2 normal, double distance, double width, Rect target,
			MouseProfile profile, Rng rng) {
		if (distance < 2.2 * width) {
			return aim;
		}
		double reach = Maths.clamp((distance - 2 * width) / (6 * width), 0, 1);
		double along;
		if (rng.chance(profile.overshoot() * reach)) {
			along = rng.between(0.25, 0.9) * width + 0.02 * distance;
		} else if (rng.chance(0.3 + 0.45 * reach)) {
			along = -Math.min(1.2 * width, Math.abs(rng.gaussian()) * 0.035 * distance + 0.1 * width);
		} else {
			return aim;
		}
		double sideways = rng.gaussian() * 0.12 * width;
		return aim.plus(direction.times(along)).plus(normal.times(sideways));
	}

	/**
	 * One submovement along a bowed line.
	 *
	 * The two control points sit a third and about two thirds of the way along,
	 * pushed sideways by the same random amount but to different degrees. That
	 * gives the slightly hooked arc of a wrist pivot instead of a symmetric
	 * bulge. The sideways push is proportional to the distance, so short and
	 * long movements keep the same shape.
	 */
	private static Segment arc(Vec2 from, Vec2 to, double curve, double duration, double asymmetry, Rng rng) {
		Vec2 span = to.minus(from);
		double length = span.length();
		Vec2 normal = span.normalized().perpendicular();
		double bend = Maths.clamp(rng.gaussian() * 0.055, -0.16, 0.16) * curve * length;
		Vec2 c1 = from.plus(span.times(rng.between(0.28, 0.38))).plus(normal.times(bend * rng.between(0.8, 1.3)));
		Vec2 c2 = from.plus(span.times(rng.between(0.62, 0.76))).plus(normal.times(bend * rng.between(0.3, 0.8)));
		return Segment.move(from, c1, c2, to, duration, asymmetry);
	}

	/**
	 * Wobble for one movement: three tremor components in the 7 to 12 Hz band
	 * of physiological hand tremor, and two slower ones for drift. Tremor
	 * amplitude follows the slot size (so it looks the same at every GUI
	 * scale); drift follows the distance and is capped.
	 */
	private static Tremor tremor(double distance, double width, double amount, Rng rng) {
		if (amount <= 0) {
			return null;
		}
		int fast = 3;
		int slow = 2;
		double[] frequency = new double[fast + slow];
		double[] ampX = new double[fast + slow];
		double[] ampY = new double[fast + slow];
		double[] phaseX = new double[fast + slow];
		double[] phaseY = new double[fast + slow];
		double tremorAmp = 0.35 * amount * width / 48.0;
		double driftAmp = Math.min(3.0 * width / 48.0, 0.012 * distance) * amount;
		for (int i = 0; i < fast + slow; i++) {
			boolean isTremor = i < fast;
			frequency[i] = isTremor ? rng.between(7, 12) : rng.between(1.5, 3.5);
			double amp = isTremor ? tremorAmp : driftAmp;
			ampX[i] = amp * rng.between(0.5, 1.0);
			ampY[i] = amp * rng.between(0.5, 1.0);
			phaseX[i] = rng.between(0, 2 * Math.PI);
			phaseY[i] = rng.between(0, 2 * Math.PI);
		}
		return new Tremor(frequency, ampX, ampY, phaseX, phaseY);
	}
}
