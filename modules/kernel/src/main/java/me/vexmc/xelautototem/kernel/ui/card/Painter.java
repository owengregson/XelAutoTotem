package me.vexmc.xelautototem.kernel.ui.card;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.MultipleGradientPaint.CycleMethod;
import java.awt.Paint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The brush the painted screen is drawn with.
 *
 * It wraps Java's own 2D graphics, which is where the rounded corners, the
 * gradients and the smooth text come from, and gives the screen the handful
 * of shapes it is built out of. Everything is measured in the units the
 * design was drawn in, with the origin at the window's top-left corner; the
 * scale to real pixels is applied once, underneath.
 */
final class Painter {
	private static final Color[] GOLD_STOPS = {new Color(Ink.GOLD_DEEP), new Color(Ink.GOLD), new Color(Ink.GOLD_LIGHT),
			new Color(Ink.GOLD), new Color(Ink.GOLD_DEEP)};
	private static final float[] GOLD_AT = {0f, 0.35f, 0.5f, 0.65f, 1f};
	/** How much wider than the thing it crosses the band of light is, as in the design. */
	private static final double SHEEN_SPAN = 2.3;

	/** Text is measured without regard to the device, so a layout does not shift with the scale. */
	private final FontRenderContext measure = new FontRenderContext(null, true, true);
	private final Map<Font, Map<String, Float>> widths = new HashMap<>();
	private final Map<Font, Map<String, GlyphVector>> shapes = new HashMap<>();
	private FontRenderContext device;
	private final List<Shape> clips = new ArrayList<>();
	private final Deque<Composite> composites = new ArrayDeque<>();
	private final Deque<AffineTransform> transforms = new ArrayDeque<>();

	private Graphics2D g;
	private double sheen;

	/**
	 * Starts drawing on {@code graphics}.
	 *
	 * @param sheen where the light crossing the gold is in its sweep, 0 to 1
	 */
	void begin(Graphics2D graphics, double sheen) {
		this.g = graphics;
		this.sheen = sheen;
		clips.clear();
		composites.clear();
		transforms.clear();
		quality(graphics);
		// Glyph layouts are made for one scale. A new window size means new ones.
		FontRenderContext now = graphics.getFontRenderContext();
		if (!now.equals(device)) {
			device = now;
			shapes.clear();
		}
	}

	static void quality(Graphics2D graphics) {
		graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		graphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
		graphics.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
	}

	Graphics2D graphics() {
		return g;
	}

	// ---- shapes -----------------------------------------------------------------------

	private static Shape round(double x, double y, double w, double h, double r) {
		double d = Math.min(Math.min(w, h), 2 * r);
		return new RoundRectangle2D.Double(x, y, w, h, d, d);
	}

	void fill(double x, double y, double w, double h, double r, int argb) {
		if (w <= 0 || h <= 0 || (argb >>> 24) == 0) {
			return;
		}
		g.setColor(new Color(argb, true));
		g.fill(r <= 0 ? new Rectangle2D.Double(x, y, w, h) : round(x, y, w, h, r));
	}

	void fill(double x, double y, double w, double h, double r, Paint paint) {
		if (w <= 0 || h <= 0) {
			return;
		}
		g.setPaint(paint);
		g.fill(r <= 0 ? new Rectangle2D.Double(x, y, w, h) : round(x, y, w, h, r));
	}

	/** A line of the given width drawn just inside the edge of a rounded box. */
	void border(double x, double y, double w, double h, double r, int argb, double width) {
		if (w <= width || h <= width || (argb >>> 24) == 0) {
			return;
		}
		double half = width / 2;
		g.setColor(new Color(argb, true));
		g.setStroke(new BasicStroke((float) width));
		g.draw(round(x + half, y + half, w - width, h - width, Math.max(0, r - half)));
	}

	void border(double x, double y, double w, double h, double r, Paint paint, double width) {
		double half = width / 2;
		g.setPaint(paint);
		g.setStroke(new BasicStroke((float) width));
		g.draw(round(x + half, y + half, w - width, h - width, Math.max(0, r - half)));
	}

	void circle(double cx, double cy, double r, int argb) {
		g.setColor(new Color(argb, true));
		g.fill(new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r));
	}

	void circle(double cx, double cy, double r, Paint paint) {
		g.setPaint(paint);
		g.fill(new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r));
	}

	void ring(double cx, double cy, double r, int argb, double width) {
		g.setColor(new Color(argb, true));
		g.setStroke(new BasicStroke((float) width));
		g.draw(new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r));
	}

	void line(double x1, double y1, double x2, double y2, int argb, double width) {
		g.setColor(new Color(argb, true));
		g.setStroke(new BasicStroke((float) width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(new Line2D.Double(x1, y1, x2, y2));
	}

	void fill(Shape shape, int argb) {
		g.setColor(new Color(argb, true));
		g.fill(shape);
	}

	void fill(Shape shape, Paint paint) {
		g.setPaint(paint);
		g.fill(shape);
	}

	void stroke(Shape shape, int argb, double width) {
		g.setColor(new Color(argb, true));
		g.setStroke(new BasicStroke((float) width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(shape);
	}

	void stroke(Shape shape, Paint paint, double width) {
		g.setPaint(paint);
		g.setStroke(new BasicStroke((float) width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(shape);
	}

	/**
	 * A soft shadow under a rounded box. Java's 2D graphics has no blur, so the
	 * shadow is built from boxes that grow and fade; a dozen of them are
	 * indistinguishable from the real thing at this size.
	 */
	void shadow(double x, double y, double w, double h, double r, double blur, double dy, double opacity) {
		int layers = 24;
		for (int i = layers; i >= 1; i--) {
			double t = i / (double) layers;
			double grow = blur * t;
			// Each layer is very faint; where they overlap, near the box, they
			// add up to the given opacity, and the outermost one is barely there.
			double a = opacity * 2.2 / layers * (1 - t) + 0.002;
			fill(x - grow, y - grow + dy, w + 2 * grow, h + 2 * grow, r + grow, Ink.alpha(0xFF000000, a));
		}
	}

	// ---- gold -------------------------------------------------------------------------

	/**
	 * Gold with a band of light travelling across it, for something that
	 * starts at {@code x} and is {@code w} wide. The band leaves one side
	 * before the next arrives at the other, as the design has it.
	 */
	Paint gold(double x, double y, double w) {
		double span = Math.max(1, w * SHEEN_SPAN);
		double centre = x + w * (-0.65 + SHEEN_SPAN * sheen);
		double start = centre - span / 2;
		return new LinearGradientPaint(new Point2D.Double(start, y), new Point2D.Double(start + span, y + span * 0.17),
				GOLD_AT, GOLD_STOPS, CycleMethod.REPEAT);
	}

	/** Gold lit from above and left, without the moving band. */
	static Paint goldStill(double x, double y, double w, double h) {
		return new LinearGradientPaint(new Point2D.Double(x, y), new Point2D.Double(x + w, y + h),
				new float[] {0f, 0.45f, 1f},
				new Color[] {new Color(0xFFF7E3A6, true), new Color(Ink.GOLD), new Color(Ink.GOLD_DEEP)});
	}

	// ---- text -------------------------------------------------------------------------

	float width(String text, Font font) {
		Map<String, Float> known = widths.computeIfAbsent(font, f -> new HashMap<>());
		Float width = known.get(text);
		if (width == null) {
			width = (float) font.getStringBounds(text, measure).getWidth();
			if (known.size() > 2000) {
				known.clear();
			}
			known.put(text, width);
		}
		return width;
	}

	/**
	 * Where the baseline goes for text of this font to look centred on
	 * {@code centreY}. Centring on the capital height, not the full line box,
	 * is what makes a label sit level with the control beside it.
	 */
	static double baseline(Font font, double centreY) {
		return centreY + font.getSize2D() * 0.355;
	}

	/** Draws text with its left edge at {@code x}, centred on {@code centreY}. Returns its width. */
	float text(String text, double x, double centreY, Font font, int argb) {
		if (text.isEmpty() || (argb >>> 24) == 0) {
			return 0;
		}
		g.setColor(new Color(argb, true));
		g.drawGlyphVector(shaped(text, font), (float) x, (float) baseline(font, centreY));
		return width(text, font);
	}

	float text(String text, double x, double centreY, Font font, Paint paint) {
		if (text.isEmpty()) {
			return 0;
		}
		g.setPaint(paint);
		g.drawGlyphVector(shaped(text, font), (float) x, (float) baseline(font, centreY));
		return width(text, font);
	}

	/**
	 * The glyphs of a string, laid out with kerning.
	 *
	 * Laying text out is by far the slowest part of drawing it, and the screen
	 * draws the same few dozen strings every frame, so each layout is kept.
	 * Drawing the kept glyphs costs a fraction of drawing the string afresh.
	 */
	private GlyphVector shaped(String text, Font font) {
		Map<String, GlyphVector> known = shapes.computeIfAbsent(font, f -> new HashMap<>());
		GlyphVector glyphs = known.get(text);
		if (glyphs == null) {
			char[] chars = text.toCharArray();
			glyphs = font.layoutGlyphVector(device, chars, 0, chars.length, Font.LAYOUT_LEFT_TO_RIGHT);
			if (known.size() > 800) {
				// Numbers being typed and changing hints make new strings; do not keep them all for ever.
				known.clear();
			}
			known.put(text, glyphs);
		}
		return glyphs;
	}

	void textRight(String text, double right, double centreY, Font font, int argb) {
		text(text, right - width(text, font), centreY, font, argb);
	}

	void textCentre(String text, double centreX, double centreY, Font font, int argb) {
		text(text, centreX - width(text, font) / 2, centreY, font, argb);
	}

	/** The longest beginning of {@code text} that fits, ended with an ellipsis when it had to be cut. */
	String fit(String text, Font font, double maxWidth) {
		if (width(text, font) <= maxWidth) {
			return text;
		}
		String dots = "…";
		int end = text.length();
		while (end > 0 && width(text.substring(0, end).trim() + dots, font) > maxWidth) {
			end--;
		}
		return text.substring(0, end).trim() + dots;
	}

	// ---- pictures ---------------------------------------------------------------------

	void image(BufferedImage image, double x, double y, double w, double h) {
		g.drawImage(image, new AffineTransform(w / image.getWidth(), 0, 0, h / image.getHeight(), x, y), null);
	}

	// ---- state ------------------------------------------------------------------------

	/** Restricts drawing to a rectangle until the matching {@link #unclip()}. */
	void clip(double x, double y, double w, double h) {
		// With no clip set, Graphics2D reports null, which a deque will not hold.
		clips.add(g.getClip());
		g.clip(new Rectangle2D.Double(x, y, w, h));
	}

	void unclip() {
		g.setClip(clips.remove(clips.size() - 1));
	}

	/** Makes everything drawn until the matching {@link #endOpacity()} this much see-through. */
	void opacity(double opacity) {
		composites.push(g.getComposite());
		float current = g.getComposite() instanceof AlphaComposite ? ((AlphaComposite) g.getComposite()).getAlpha() : 1f;
		g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER,
				(float) Math.max(0, Math.min(1, current * opacity))));
	}

	void endOpacity() {
		g.setComposite(composites.pop());
	}

	void shift(double dx, double dy) {
		transforms.push(g.getTransform());
		g.translate(dx, dy);
	}

	/** Scales about a point, for a button that gives a little when pressed. */
	void scaleAbout(double cx, double cy, double factor) {
		transforms.push(g.getTransform());
		g.translate(cx, cy);
		g.scale(factor, factor);
		g.translate(-cx, -cy);
	}

	void endShift() {
		g.setTransform(transforms.pop());
	}
}
