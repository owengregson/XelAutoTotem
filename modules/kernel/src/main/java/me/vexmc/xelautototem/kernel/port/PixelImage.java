package me.vexmc.xelautototem.kernel.port;

/**
 * A picture the kernel has drawn itself, handed to the game to put on screen.
 *
 * The settings screen is painted in the kernel, pixel by pixel, so that it can
 * have rounded corners, gradients and smooth text on every Minecraft version.
 * All an adapter has to do is show the result, and this is the result.
 *
 * Pixels are stored one {@code int} each, row by row from the top, as
 * 0xAABBGGRR with alpha not multiplied in. Written to memory on a
 * little-endian machine that is the byte order red, green, blue, alpha, which
 * is what Minecraft's textures hold, so an adapter can copy the array across
 * without touching it.
 */
public final class PixelImage {
	private int width;
	private int height;
	private int[] pixels = new int[0];
	private long revision;

	public int width() {
		return width;
	}

	public int height() {
		return height;
	}

	/** The pixels, {@code width * height} of them. The array is reused between frames. */
	public int[] pixels() {
		return pixels;
	}

	/**
	 * Goes up every time the pixels change. An adapter that remembers the
	 * revision it last uploaded can skip the upload when nothing moved.
	 */
	public long revision() {
		return revision;
	}

	/** Makes room for a picture of the given size. Returns true when the size changed. */
	public boolean resize(int newWidth, int newHeight) {
		if (newWidth == width && newHeight == height) {
			return false;
		}
		width = newWidth;
		height = newHeight;
		pixels = new int[newWidth * newHeight];
		revision++;
		return true;
	}

	/** Call after writing to {@link #pixels()}. */
	public void changed() {
		revision++;
	}
}
