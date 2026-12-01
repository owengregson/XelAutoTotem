package me.vexmc.xelautototem.kernel.util;

/** An axis-aligned rectangle given by its top-left corner and size. */
public record Rect(double x, double y, double width, double height) {
	public double right() {
		return x + width;
	}

	public double bottom() {
		return y + height;
	}

	public Vec2 center() {
		return new Vec2(x + width / 2, y + height / 2);
	}

	public boolean contains(double px, double py) {
		return px >= x && px < right() && py >= y && py < bottom();
	}

	public boolean contains(Vec2 p) {
		return contains(p.x(), p.y());
	}

	/** This rectangle shrunk by {@code margin} on every side, never below a point at its centre. */
	public Rect inset(double margin) {
		double mx = Math.min(margin, width / 2);
		double my = Math.min(margin, height / 2);
		return new Rect(x + mx, y + my, width - 2 * mx, height - 2 * my);
	}

	/** The point of this rectangle closest to {@code p}. */
	public Vec2 clamp(Vec2 p) {
		return new Vec2(Maths.clamp(p.x(), x, right()), Maths.clamp(p.y(), y, bottom()));
	}

	/** Distance from {@code p} to the nearest point of this rectangle; zero inside. */
	public double distanceTo(Vec2 p) {
		return clamp(p).distanceTo(p);
	}
}
