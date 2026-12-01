package me.vexmc.xelautototem.kernel.config;

/** An inclusive pair of bounds, used for every randomised delay. */
public record Range(int min, int max) {
	public static Range of(int min, int max) {
		return new Range(min, max);
	}

	public int width() {
		return max - min;
	}

	public double midpoint() {
		return (min + max) / 2.0;
	}
}
