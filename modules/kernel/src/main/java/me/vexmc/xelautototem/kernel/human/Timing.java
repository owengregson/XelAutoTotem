package me.vexmc.xelautototem.kernel.human;

import me.vexmc.xelautototem.kernel.config.Choices.Spread;
import me.vexmc.xelautototem.kernel.config.Choices.Variation;
import me.vexmc.xelautototem.kernel.config.Option;
import me.vexmc.xelautototem.kernel.config.Options;
import me.vexmc.xelautototem.kernel.config.Range;
import me.vexmc.xelautototem.kernel.config.Settings;
import me.vexmc.xelautototem.kernel.util.Maths;
import me.vexmc.xelautototem.kernel.util.Rng;

/**
 * Draws the delays between the steps of a refill.
 *
 * Three things keep a series of delays from looking drawn out of a hat:
 *
 * <ul>
 * <li>the shape: human reaction times are right-skewed, bunched near the fast
 * end with a tail of slow ones, not flat and not symmetric;</li>
 * <li>a tempo that is drawn once per refill and nudges every delay of that
 * refill the same way, so a quick refill is quick throughout, and that drifts
 * slowly from one refill to the next instead of jumping;</li>
 * <li>an occasional lapse, where the first reaction takes about twice as
 * long.</li>
 * </ul>
 *
 * The player sets one typical value per step and one variation for all of
 * them; {@link #band} turns the two into the range a delay is drawn from.
 * Apart from a lapse, a delay never leaves that range.
 */
public final class Timing {
	// Kumaraswamy(a, b) on [0, 1]: mode near 0.3 with a tail toward 1. It has a
	// closed-form inverse CDF, which a Beta distribution of the same shape lacks.
	private static final double SKEW_A = 1.6;
	private static final double SKEW_B = 3.0;
	/** The mean of that distribution, b * B(1 + 1/a, b). */
	private static final double SKEW_MEAN = 0.388;

	/**
	 * How strongly the tempo bends a delay toward one end of its range. The
	 * position p in [0, 1] becomes p^exp(-strength * tempo), which stays in
	 * [0, 1] without piling delays up on the bounds the way clamping would.
	 */
	private static final double TEMPO_STRENGTH = 1.5;
	/** Share of the previous refill's tempo carried into the next. */
	private static final double TEMPO_MEMORY = 0.55;

	private final Rng rng;
	private double tempo;

	public Timing(Rng rng) {
		this.rng = rng;
	}

	/** Starts a new refill: the tempo moves part of the way toward a fresh draw. */
	public void beginRefill() {
		double fresh = Maths.clamp(rng.gaussian() * 0.8, -1, 1);
		tempo = Maths.clamp(tempo * TEMPO_MEMORY + fresh * (1 - TEMPO_MEMORY), -1, 1);
	}

	/** Current tempo in [-1, 1]. Negative is quicker than usual, positive slower. */
	public double tempo() {
		return tempo;
	}

	/** A delay in milliseconds from the given range. */
	public double sample(Range range, Spread spread) {
		if (range.width() <= 0) {
			return range.min();
		}
		double position = Math.pow(unit(spread, rng), Math.exp(-TEMPO_STRENGTH * tempo));
		return range.min() + position * range.width();
	}

	/** A delay in milliseconds for one of the timing options, under the given settings. */
	public double sample(Settings settings, Option.Number option) {
		return sample(band(settings, option), settings.get(Options.SPREAD));
	}

	/** The range the delays of one timing option land in under the given settings. */
	public static Range band(Settings settings, Option.Number option) {
		return band(settings.get(option), settings.get(Options.VARIATION), settings.get(Options.SPREAD));
	}

	/**
	 * The range of delays around a typical value.
	 *
	 * The band is as wide as the variation says, and it is placed so that the
	 * average delay comes out at the typical value. A flat or bell shape has its
	 * average in the middle, so the band sits evenly around the number. The
	 * human shape has its average below the middle, with a slow tail, so the
	 * band reaches further above the number than below it.
	 */
	public static Range band(int typical, Variation variation, Spread spread) {
		double width = 2.0 * typical * variation.percent() / 100.0;
		double mean = spread == Spread.HUMAN ? SKEW_MEAN : 0.5;
		int low = (int) Math.round(Math.max(0, typical - mean * width));
		return Range.of(low, (int) Math.round(low + width));
	}

	/**
	 * The delay before the first action of a refill, including the chance of a
	 * lapse. With the reaction at zero the answer is always zero: an instant
	 * configuration stays instant.
	 */
	public double reaction(Settings settings) {
		Range range = band(settings, Options.REACTION);
		double delay = sample(range, settings.get(Options.SPREAD));
		if (range.max() > 0 && rng.chance(settings.get(Options.LAPSE) / 100.0)) {
			delay = Math.max(delay * rng.between(1.7, 2.6), delay + 80);
		}
		return delay;
	}

	/** One draw in [0, 1] with the given shape. */
	static double unit(Spread spread, Rng rng) {
		switch (spread) {
			case UNIFORM:
				return rng.unit();
			case BELL:
				return Maths.clamp(0.5 + rng.gaussian() * 0.17, 0, 1);
			case HUMAN:
			default:
				double u = rng.unit();
				return Math.pow(1 - Math.pow(1 - u, 1 / SKEW_B), 1 / SKEW_A);
		}
	}
}
