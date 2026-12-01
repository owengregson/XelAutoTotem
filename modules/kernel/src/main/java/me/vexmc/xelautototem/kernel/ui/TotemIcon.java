package me.vexmc.xelautototem.kernel.ui;

import me.vexmc.xelautototem.kernel.port.Canvas;

/**
 * The mod's totem glyph, 16 by 16, drawn with plain rectangles.
 *
 * Drawing an actual item needs an item stack and the item renderer, both of
 * which changed shape repeatedly across the supported versions (and stacks
 * cannot even be created before a world is loaded on 26.1 and later). A
 * sprite made of fills needs nothing but {@link Canvas#fill}, so it works on
 * every version and on the title screen.
 */
final class TotemIcon {
	private static final String[] ROWS = {
			"................",
			".....KKKKKK.....",
			"....KLGGGGDK....",
			"....KGEGGEDK....",
			"....KGGGGGDK....",
			"..KKKKGDDGKKKK..",
			".KLGGKGGGGKGGDK.",
			".KGGGGGGGGGGGDK.",
			".KKKKGGEEGDKKKK.",
			"....KGGEEGDK....",
			"....KGGGGGDK....",
			"....KLGGGGDK....",
			".....KGGGDK.....",
			".....KGGGDK.....",
			"......KKKK......",
			"................",
	};

	private TotemIcon() {
	}

	static void draw(Canvas canvas, int x, int y) {
		for (int row = 0; row < ROWS.length; row++) {
			String line = ROWS[row];
			int start = 0;
			while (start < line.length()) {
				char pixel = line.charAt(start);
				int end = start + 1;
				while (end < line.length() && line.charAt(end) == pixel) {
					end++;
				}
				int colour = colour(pixel);
				if (colour != 0) {
					canvas.fill(x + start, y + row, end - start, 1, colour);
				}
				start = end;
			}
		}
	}

	private static int colour(char pixel) {
		switch (pixel) {
			case 'K':
				return 0xFF3B2A0E;
			case 'G':
				return 0xFFE9C46A;
			case 'D':
				return 0xFFB98A2F;
			case 'L':
				return 0xFFFFF0B3;
			case 'E':
				return 0xFF2FBF71;
			default:
				return 0;
		}
	}
}
