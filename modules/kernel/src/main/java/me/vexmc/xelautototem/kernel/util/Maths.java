package me.vexmc.xelautototem.kernel.util;

/** Small numeric helpers. ({@code Math.clamp} only arrived in Java 21; the kernel targets 16.) */
public final class Maths {
	private Maths() {
	}

	public static double clamp(double value, double min, double max) {
		return value < min ? min : Math.min(value, max);
	}

	public static int clamp(int value, int min, int max) {
		return value < min ? min : Math.min(value, max);
	}

	public static double lerp(double a, double b, double t) {
		return a + (b - a) * t;
	}

	/** Where {@code value} sits between {@code a} and {@code b}, clamped to [0, 1]. */
	public static double inverseLerp(double a, double b, double value) {
		return a == b ? 0 : clamp((value - a) / (b - a), 0, 1);
	}

	public static double log2(double value) {
		return Math.log(value) / Math.log(2);
	}
}
