package me.vexmc.xelautototem.kernel.port;

/**
 * The few drawing operations the kernel's own interface needs.
 *
 * The settings screen and the HUD are drawn entirely by the kernel through
 * this, which is why they look and behave the same on every Minecraft version
 * while each adapter only has to supply these calls.
 *
 * Coordinates are in GUI-scaled pixels with the origin at the top left, as in
 * the game's own screens. Colours are 0xAARRGGBB.
 */
public interface Canvas {
	int width();

	int height();

	/** Fills a rectangle. A zero or negative size draws nothing. */
	void fill(int x, int y, int width, int height, int argb);

	/** Draws one line of text with its top-left corner at (x, y). */
	void text(String text, int x, int y, int argb, boolean shadow);

	int textWidth(String text);

	/** Height of a line of text, 9 in the default font. */
	int lineHeight();

	/** Restricts drawing to a rectangle until the matching {@link #unclip()}. Clips nest. */
	void clip(int x, int y, int width, int height);

	void unclip();

	// ---- pictures ---------------------------------------------------------------
	//
	// Optional. A canvas that can show a PixelImage reports the real size of
	// its surface; one that cannot reports zero, and the kernel falls back to
	// drawing with the calls above.

	/** Width of the surface in real pixels, not GUI-scaled ones, or 0 when {@link #image} is not supported. */
	default int pixelWidth() {
		return 0;
	}

	/** Height of the surface in real pixels, or 0 when {@link #image} is not supported. */
	default int pixelHeight() {
		return 0;
	}

	/**
	 * Draws a picture pixel for pixel, with its top-left corner at the given
	 * real pixel of the surface. No scaling and no filtering: one pixel of the
	 * picture lands on one pixel of the screen.
	 */
	default void image(PixelImage image, int pixelX, int pixelY) {
		throw new UnsupportedOperationException("this canvas cannot draw images");
	}
}
