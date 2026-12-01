package me.vexmc.xelautototem.kernel.util;

import java.util.SplittableRandom;

/**
 * The single source of randomness in the kernel.
 *
 * Everything that varies (delays, cursor paths, slot choice) draws from one of
 * these, so a test can pin a seed and replay a whole refill deterministically.
 */
public final class Rng {
	private final SplittableRandom random;
	private double spareGaussian;
	private boolean hasSpare;

	public Rng(long seed) {
		this.random = new SplittableRandom(seed);
	}

	public static Rng seededFromClock() {
		return new Rng(System.nanoTime() ^ 0x9E3779B97F4A7C15L);
	}

	/** Uniform in [0, 1). */
	public double unit() {
		return random.nextDouble();
	}

	/** Uniform in [min, max). Returns min when the bounds are equal or inverted. */
	public double between(double min, double max) {
		return max <= min ? min : min + random.nextDouble() * (max - min);
	}

	/** Uniform integer in [min, max], both inclusive. */
	public int intBetween(int min, int max) {
		return max <= min ? min : min + random.nextInt(max - min + 1);
	}

	public boolean chance(double probability) {
		return probability > 0 && random.nextDouble() < probability;
	}

	/** Standard normal, by the Marsaglia polar method. */
	public double gaussian() {
		if (hasSpare) {
			hasSpare = false;
			return spareGaussian;
		}
		double u;
		double v;
		double s;
		do {
			u = random.nextDouble() * 2 - 1;
			v = random.nextDouble() * 2 - 1;
			s = u * u + v * v;
		} while (s >= 1 || s == 0);
		double scale = Math.sqrt(-2 * Math.log(s) / s);
		spareGaussian = v * scale;
		hasSpare = true;
		return u * scale;
	}

	public double gaussian(double mean, double deviation) {
		return mean + gaussian() * deviation;
	}

	/** Either -1 or 1. */
	public int sign() {
		return random.nextBoolean() ? 1 : -1;
	}

	/** A child generator whose stream is independent of this one's future draws. */
	public Rng fork() {
		return new Rng(random.nextLong());
	}
}
