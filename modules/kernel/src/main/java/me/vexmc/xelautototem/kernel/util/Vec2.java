package me.vexmc.xelautototem.kernel.util;

/** A point or displacement, in whatever unit the caller is working in. */
public record Vec2(double x, double y) {
	public static final Vec2 ZERO = new Vec2(0, 0);

	public Vec2 plus(Vec2 o) {
		return new Vec2(x + o.x, y + o.y);
	}

	public Vec2 minus(Vec2 o) {
		return new Vec2(x - o.x, y - o.y);
	}

	public Vec2 times(double k) {
		return new Vec2(x * k, y * k);
	}

	public double length() {
		return Math.sqrt(x * x + y * y);
	}

	public double distanceTo(Vec2 o) {
		return minus(o).length();
	}

	/** Unit vector in this direction, or zero for a zero vector. */
	public Vec2 normalized() {
		double len = length();
		return len < 1e-9 ? ZERO : new Vec2(x / len, y / len);
	}

	/** This vector turned a quarter turn. */
	public Vec2 perpendicular() {
		return new Vec2(-y, x);
	}

	public double dot(Vec2 o) {
		return x * o.x + y * o.y;
	}

	public static Vec2 lerp(Vec2 a, Vec2 b, double t) {
		return new Vec2(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t);
	}
}
