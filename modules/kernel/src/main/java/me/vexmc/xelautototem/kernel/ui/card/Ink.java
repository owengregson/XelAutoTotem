package me.vexmc.xelautototem.kernel.ui.card;

import java.awt.Font;
import java.awt.font.TextAttribute;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * The look of the painted settings screen: its colours and its typeface.
 *
 * Colours are 0xAARRGGBB. The palette is the mod's own, a dark slate with the
 * gold of a Totem of Undying and the green of its eyes. Gold is kept for what
 * is selected or switched on, so that it still means something.
 */
final class Ink {
	private Ink() {
	}

	// ---- surfaces, darkest to lightest ---------------------------------------------

	/** Sunk areas: number boxes, the preview, segmented controls. */
	static final int WELL = 0xFF0C0E10;
	/** The window itself, seen in the rail. */
	static final int WINDOW = 0xFF0F1214;
	/** The page beside the rail. */
	static final int PAGE = 0xFF14171A;
	/** A card on the page. */
	static final int CARD = 0xFF191C20;
	/** A raised thing on a well: the chosen segment, a menu. */
	static final int RAISED = 0xFF23272C;

	/** Hairlines, as white at low opacity so they sit on any surface. */
	static final int LINE = 0x0EFFFFFF;
	static final int LINE_STRONG = 0x14FFFFFF;

	// ---- text -----------------------------------------------------------------------

	static final int TEXT = 0xFFE8ECEF;
	static final int TEXT_HEAD = 0xFFC9D0D6;
	static final int TEXT_SOFT = 0xFF8E99A2;
	static final int TEXT_FAINT = 0xFF6B757E;

	// ---- gold and green -------------------------------------------------------------

	static final int GOLD = 0xFFE9C46A;
	static final int GOLD_LIGHT = 0xFFFFF3C4;
	static final int GOLD_DEEP = 0xFFB8892E;
	/** Gold for small text on dark, muted so a line of it does not shout. */
	static final int GOLD_SOFT = 0xFFC9B27A;
	/** Text and marks on a gold surface. */
	static final int ON_GOLD = 0xFF14110A;

	static final int GREEN = 0xFF5CD68D;
	static final int AMBER = 0xFFF2A65A;
	static final int RED = 0xFFE5604D;

	/** Dims the game behind the window. */
	static final int SCRIM = 0xB8080A0C;

	static int alpha(int argb, double opacity) {
		int a = (int) Math.round(((argb >>> 24) & 0xFF) * Math.max(0, Math.min(1, opacity)));
		return (argb & 0x00FFFFFF) | (a << 24);
	}

	/** A colour part of the way from one to another, each channel on its own. */
	static int mix(int from, int to, double t) {
		t = Math.max(0, Math.min(1, t));
		int a = channel(from >>> 24, to >>> 24, t);
		int r = channel(from >>> 16, to >>> 16, t);
		int g = channel(from >>> 8, to >>> 8, t);
		int b = channel(from, to, t);
		return (a << 24) | (r << 16) | (g << 8) | b;
	}

	private static int channel(int from, int to, double t) {
		from &= 0xFF;
		to &= 0xFF;
		return (int) Math.round(from + (to - from) * t);
	}

	// ---- type -----------------------------------------------------------------------

	static final int REGULAR = 0;
	static final int MEDIUM = 1;
	static final int SEMIBOLD = 2;
	static final int BOLD = 3;

	private static final String[] FILES = {"Manrope-Regular.ttf", "Manrope-Medium.ttf", "Manrope-SemiBold.ttf",
			"Manrope-Bold.ttf"};
	private static final Font[] FACES = new Font[FILES.length];
	private static final Map<Long, Font> SIZED = new HashMap<>();

	/**
	 * The typeface at a weight and size. The four weights of Manrope travel in
	 * the jar; if one cannot be read the system's sans-serif stands in, so a
	 * damaged jar costs the look and not the screen.
	 */
	static Font font(int weight, float size) {
		long key = ((long) weight << 32) | Float.floatToIntBits(size);
		Font sized = SIZED.get(key);
		if (sized == null) {
			Map<TextAttribute, Object> attributes = new HashMap<>();
			attributes.put(TextAttribute.SIZE, size);
			attributes.put(TextAttribute.KERNING, TextAttribute.KERNING_ON);
			sized = face(weight).deriveFont(attributes);
			SIZED.put(key, sized);
		}
		return sized;
	}

	private static Font face(int weight) {
		Font face = FACES[weight];
		if (face == null) {
			face = load(FILES[weight]);
			if (face == null) {
				face = new Font(Font.SANS_SERIF, weight >= SEMIBOLD ? Font.BOLD : Font.PLAIN, 12);
			}
			FACES[weight] = face;
		}
		return face;
	}

	private static Font load(String file) {
		try (InputStream in = Ink.class.getResourceAsStream("/assets/xelautototem/fonts/" + file)) {
			return in == null ? null : Font.createFont(Font.TRUETYPE_FONT, in);
		} catch (Exception e) {
			return null;
		}
	}
}
