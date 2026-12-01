package me.vexmc.xelautototem.kernel.ui.card;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;

import javax.imageio.ImageIO;

import me.vexmc.xelautototem.kernel.config.Section;

/**
 * The small drawings of the painted screen: one icon per section, the arrows
 * and ticks of its controls, the mouse pointer of the preview, and the mod's
 * logo cut to the rounded square it is shown in.
 *
 * Icons are outlines on a 16 by 16 grid, drawn with a 1.5 wide round pen, so
 * they stay sharp at any scale and take the colour of the text beside them.
 */
final class Glyphs {
	private Glyphs() {
	}

	/**
	 * A square with continuously rounded corners, the shape of an app icon.
	 *
	 * A rounded rectangle joins a straight side to a quarter circle, and the
	 * eye catches the join. Here the corner starts turning earlier and more
	 * gently, which is what makes the shape read as one piece. It is the curve
	 * |x|^n + |y|^n = 1 with n = 5.
	 */
	static Shape squircle(double x, double y, double size) {
		double half = size / 2;
		double power = 2.0 / 5.0;
		Path2D.Double path = new Path2D.Double();
		int steps = 96;
		for (int i = 0; i <= steps; i++) {
			double angle = 2 * Math.PI * i / steps;
			double cos = Math.cos(angle);
			double sin = Math.sin(angle);
			double px = x + half + half * Math.signum(cos) * Math.pow(Math.abs(cos), power);
			double py = y + half + half * Math.signum(sin) * Math.pow(Math.abs(sin), power);
			if (i == 0) {
				path.moveTo(px, py);
			} else {
				path.lineTo(px, py);
			}
		}
		path.closePath();
		return path;
	}

	/**
	 * The mod's logo, scaled to {@code pixels} on a side and cut to a squircle
	 * with a smooth edge. Returns null when the picture cannot be read.
	 *
	 * The cutting is done here, into the picture's own transparency, because a
	 * clip region in Java's 2D graphics has a hard, stair-stepped edge.
	 */
	static BufferedImage logo(int pixels) {
		BufferedImage source;
		try (InputStream in = Glyphs.class.getResourceAsStream("/assets/xelautototem/icon.png")) {
			if (in == null) {
				return null;
			}
			source = ImageIO.read(in);
		} catch (Exception e) {
			return null;
		}
		if (source == null || pixels <= 0) {
			return null;
		}
		// Halving repeatedly before the final resize keeps a 400 pixel picture
		// crisp at 60; one big jump would average too few of its pixels.
		BufferedImage current = source;
		while (current.getWidth() / 2 >= pixels * 1.2) {
			BufferedImage half = new BufferedImage(current.getWidth() / 2, current.getHeight() / 2,
					BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = half.createGraphics();
			Painter.quality(g);
			g.drawImage(current, 0, 0, half.getWidth(), half.getHeight(), null);
			g.dispose();
			current = half;
		}
		BufferedImage out = new BufferedImage(pixels, pixels, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = out.createGraphics();
		Painter.quality(g);
		g.setColor(Color.WHITE);
		g.fill(squircle(0, 0, pixels));
		g.setComposite(AlphaComposite.SrcIn);
		g.drawImage(current, 0, 0, pixels, pixels, null);
		g.dispose();
		return out;
	}

	// ---- section icons ---------------------------------------------------------------

	/**
	 * Draws a section's icon in a box {@code size} on a side.
	 *
	 * @param ground the colour behind the icon, used to knock out the knobs of the sliders icon
	 */
	static void section(Painter p, Section section, double x, double y, double size, int argb, int ground) {
		p.shift(x, y);
		p.graphics().scale(size / 16, size / 16);
		double pen = 1.5;
		switch (section) {
			case GENERAL: {
				Path2D.Double rails = new Path2D.Double();
				rails.moveTo(2, 5);
				rails.lineTo(14, 5);
				rails.moveTo(2, 11);
				rails.lineTo(14, 11);
				p.stroke(rails, argb, pen);
				for (double[] knob : new double[][] {{6, 5}, {10, 11}}) {
					Shape circle = new Ellipse2D.Double(knob[0] - 1.8, knob[1] - 1.8, 3.6, 3.6);
					p.fill(circle, ground);
					p.stroke(circle, argb, pen);
				}
				break;
			}
			case TIMING: {
				p.stroke(new Ellipse2D.Double(3, 4, 10, 10), argb, pen);
				Path2D.Double hands = new Path2D.Double();
				hands.moveTo(8, 9);
				hands.lineTo(8, 6.5);
				hands.moveTo(6.5, 2);
				hands.lineTo(9.5, 2);
				p.stroke(hands, argb, pen);
				break;
			}
			case MOUSE:
				p.stroke(pointer(4, 2, 1), argb, pen);
				break;
			case TRIGGERS: {
				Path2D.Double bolt = new Path2D.Double();
				bolt.moveTo(9, 1.5);
				bolt.lineTo(3.5, 9);
				bolt.lineTo(7.5, 9);
				bolt.lineTo(6.5, 14.5);
				bolt.lineTo(12.5, 7);
				bolt.lineTo(8.5, 7);
				bolt.closePath();
				p.stroke(bolt, argb, pen);
				break;
			}
			case HOTBAR: {
				p.stroke(new RoundRectangle2D.Double(1.5, 5.5, 13, 5, 2, 2), argb, pen);
				Path2D.Double walls = new Path2D.Double();
				walls.moveTo(5.8, 5.5);
				walls.lineTo(5.8, 10.5);
				walls.moveTo(10.2, 5.5);
				walls.lineTo(10.2, 10.5);
				p.stroke(walls, argb, pen);
				break;
			}
			case HUD: {
				p.stroke(new RoundRectangle2D.Double(2, 3, 12, 8, 3, 3), argb, pen);
				Path2D.Double foot = new Path2D.Double();
				foot.moveTo(6, 14);
				foot.lineTo(10, 14);
				p.stroke(foot, argb, pen);
				break;
			}
			case ADVANCED:
			default: {
				Path2D.Double dashes = new Path2D.Double();
				double[][] runs = {{3, 4, 6}, {9, 4, 13}, {3, 8, 10}, {13, 8, 13}, {3, 12, 4}, {7, 12, 13}};
				for (double[] run : runs) {
					dashes.moveTo(run[0], run[1]);
					dashes.lineTo(run[2], run[1]);
				}
				p.stroke(dashes, argb, pen);
				break;
			}
		}
		p.endShift();
	}

	// ---- control marks ---------------------------------------------------------------

	/** A mouse pointer with its tip at (x, y), {@code scale} times the 9 by 14 size it is drawn at. */
	static Shape pointer(double x, double y, double scale) {
		Path2D.Double arrow = new Path2D.Double();
		arrow.moveTo(x, y);
		arrow.lineTo(x, y + 11 * scale);
		arrow.lineTo(x + 3 * scale, y + 8.2 * scale);
		arrow.lineTo(x + 8 * scale, y + 8.2 * scale);
		arrow.closePath();
		return arrow;
	}

	static void minus(Painter p, double cx, double cy, int argb) {
		p.line(cx - 3.5, cy, cx + 3.5, cy, argb, 1.5);
	}

	static void plus(Painter p, double cx, double cy, int argb) {
		p.line(cx - 3.5, cy, cx + 3.5, cy, argb, 1.5);
		p.line(cx, cy - 3.5, cx, cy + 3.5, argb, 1.5);
	}

	/** A chevron pointing down, or up when {@code turn} is 1. Values between turn it part of the way. */
	static void chevron(Painter p, double cx, double cy, double turn, int argb) {
		double dip = 2.2 * (1 - 2 * turn);
		Path2D.Double v = new Path2D.Double();
		v.moveTo(cx - 3.6, cy - dip / 2);
		v.lineTo(cx, cy + dip / 2);
		v.lineTo(cx + 3.6, cy - dip / 2);
		p.stroke(v, argb, 1.5);
	}

	static void tick(Painter p, double cx, double cy, int argb) {
		Path2D.Double v = new Path2D.Double();
		v.moveTo(cx - 3.6, cy + 0.2);
		v.lineTo(cx - 1.1, cy + 2.7);
		v.lineTo(cx + 3.8, cy - 2.6);
		p.stroke(v, argb, 1.6);
	}
}
