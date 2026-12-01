package me.vexmc.xelautototem.kernel.human;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

import me.vexmc.xelautototem.kernel.config.Choices.Spread;
import me.vexmc.xelautototem.kernel.config.Choices.Variation;
import me.vexmc.xelautototem.kernel.config.Options;
import me.vexmc.xelautototem.kernel.config.Range;
import me.vexmc.xelautototem.kernel.config.Settings;
import me.vexmc.xelautototem.kernel.util.Rng;

class TimingTest {
	private static final Range RANGE = Range.of(100, 300);

	private static double[] draw(Spread spread, int n, long seed) {
		Timing timing = new Timing(new Rng(seed));
		double[] out = new double[n];
		for (int i = 0; i < n; i++) {
			timing.beginRefill();
			out[i] = timing.sample(RANGE, spread);
		}
		Arrays.sort(out);
		return out;
	}

	@Test
	void everyDelayStaysInsideItsRange() {
		for (Spread spread : Spread.values()) {
			double[] sorted = draw(spread, 20_000, 1);
			assertTrue(sorted[0] >= RANGE.min(), spread + " min " + sorted[0]);
			assertTrue(sorted[sorted.length - 1] <= RANGE.max(), spread + " max " + sorted[sorted.length - 1]);
		}
	}

	@Test
	void humanSpreadIsSkewedTowardTheFastEnd() {
		double[] sorted = draw(Spread.HUMAN, 20_000, 2);
		double median = sorted[sorted.length / 2];
		double mean = Arrays.stream(sorted).average().orElse(0);
		assertTrue(median < RANGE.midpoint(), "median " + median);
		assertTrue(mean > median, "a right-skewed distribution has its mean above its median");
		// And there really is a slow tail.
		assertTrue(sorted[(int) (sorted.length * 0.97)] > RANGE.min() + 0.7 * RANGE.width());
	}

	@Test
	void bellSpreadCentresOnTheMiddle() {
		double[] sorted = draw(Spread.BELL, 20_000, 3);
		assertEquals(RANGE.midpoint(), sorted[sorted.length / 2], 15);
	}

	@Test
	void flatSpreadCoversTheRangeEvenly() {
		double[] sorted = draw(Spread.UNIFORM, 20_000, 4);
		// The per-refill tempo bends each draw a little, so "flat" is flat on
		// average over many refills, to within a few percent of the range.
		assertEquals(RANGE.min() + RANGE.width() * 0.25, sorted[sorted.length / 4], 22);
		assertEquals(RANGE.min() + RANGE.width() * 0.75, sorted[sorted.length * 3 / 4], 22);
	}

	@Test
	void delaysWithinOneRefillShareATempo() {
		// Two delays drawn in the same refill should lean the same way more
		// often than two delays from unrelated refills would.
		Timing timing = new Timing(new Rng(5));
		int n = 20_000;
		double[] a = new double[n];
		double[] b = new double[n];
		for (int i = 0; i < n; i++) {
			timing.beginRefill();
			a[i] = timing.sample(RANGE, Spread.UNIFORM);
			b[i] = timing.sample(RANGE, Spread.UNIFORM);
		}
		assertTrue(correlation(a, b) > 0.1, "correlation " + correlation(a, b));
	}

	@Test
	void tempoDriftsInsteadOfJumping() {
		Timing timing = new Timing(new Rng(6));
		int n = 20_000;
		double[] now = new double[n];
		double[] next = new double[n];
		timing.beginRefill();
		double previous = timing.tempo();
		for (int i = 0; i < n; i++) {
			timing.beginRefill();
			now[i] = previous;
			next[i] = timing.tempo();
			previous = next[i];
		}
		assertTrue(correlation(now, next) > 0.3, "consecutive refills should resemble each other");
	}

	@Test
	void aFixedRangeIsExact() {
		Timing timing = new Timing(new Rng(7));
		for (int i = 0; i < 100; i++) {
			timing.beginRefill();
			assertEquals(250, timing.sample(Range.of(250, 250), Spread.HUMAN));
		}
	}

	@Test
	void theBandIsAsWideAsTheVariationSays() {
		for (Spread spread : Spread.values()) {
			assertEquals(0, Timing.band(200, Variation.NONE, spread).width(), spread + ": no variation, no width");
			assertEquals(80, Timing.band(200, Variation.TIGHT, spread).width(), spread + ": a fifth either way");
			assertEquals(160, Timing.band(200, Variation.NATURAL, spread).width());
			assertEquals(240, Timing.band(200, Variation.LOOSE, spread).width());
		}
		assertEquals(Range.of(120, 280), Timing.band(200, Variation.NATURAL, Spread.UNIFORM), "a flat shape sits evenly");
		Range human = Timing.band(200, Variation.NATURAL, Spread.HUMAN);
		assertTrue(200 - human.min() < human.max() - 200, "the human shape reaches further above than below: " + human);
		assertEquals(Range.of(0, 0), Timing.band(0, Variation.LOOSE, Spread.HUMAN), "instant stays instant");
	}

	@Test
	void delaysAverageTheTypicalValue() {
		// The number the player sets is what a delay comes to on average,
		// whichever shape and however much variation.
		for (Spread spread : Spread.values()) {
			for (Variation variation : Variation.values()) {
				Settings settings = Settings.defaults().with(Options.DWELL, 200).with(Options.SPREAD, spread)
						.with(Options.VARIATION, variation);
				Timing timing = new Timing(new Rng(11));
				double sum = 0;
				int n = 20_000;
				for (int i = 0; i < n; i++) {
					timing.beginRefill();
					sum += timing.sample(settings, Options.DWELL);
				}
				assertEquals(200, sum / n, 8, spread + " " + variation);
			}
		}
	}

	@Test
	void lapsesHappenAboutAsOftenAsConfigured() {
		Settings settings = Settings.defaults().with(Options.REACTION, 200).with(Options.LAPSE, 10);
		Range band = Timing.band(settings, Options.REACTION);
		Timing timing = new Timing(new Rng(8));
		int lapses = 0;
		int n = 20_000;
		for (int i = 0; i < n; i++) {
			timing.beginRefill();
			if (timing.reaction(settings) > band.max()) {
				lapses++;
			}
		}
		double rate = lapses / (double) n;
		assertTrue(rate > 0.05 && rate < 0.11, "lapse rate " + rate);
	}

	@Test
	void instantSettingsNeverLapse() {
		Settings settings = Settings.defaults().with(Options.REACTION, 0).with(Options.LAPSE, 30);
		Timing timing = new Timing(new Rng(9));
		for (int i = 0; i < 2000; i++) {
			assertEquals(0, timing.reaction(settings));
		}
	}

	private static double correlation(double[] x, double[] y) {
		double meanX = Arrays.stream(x).average().orElse(0);
		double meanY = Arrays.stream(y).average().orElse(0);
		double covariance = 0;
		double varianceX = 0;
		double varianceY = 0;
		for (int i = 0; i < x.length; i++) {
			covariance += (x[i] - meanX) * (y[i] - meanY);
			varianceX += (x[i] - meanX) * (x[i] - meanX);
			varianceY += (y[i] - meanY) * (y[i] - meanY);
		}
		return covariance / Math.sqrt(varianceX * varianceY);
	}
}
