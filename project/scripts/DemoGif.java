import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.imageio.ImageIO;

/**
 * Turns the frames a demo run saved into one animated GIF. Run by demo.py:
 *
 *   java project/scripts/DemoGif.java &lt;instance directory&gt; &lt;output.gif&gt; [--from N] [--to N] [--hold MS] [--cursor-scale S]
 *
 * The instance directory holds xat-demo.txt, written by the in-game recorder
 * (modules/tester, class Demo), and the screenshots it lists. Each line gives
 * a frame, the millisecond it was taken at, which screen was open and where
 * the cursor was.
 *
 * The pointer is drawn by the operating system, not by the game, so it is in
 * no screenshot. It is drawn back in here, at the recorded position, on the
 * frames where a screen was open (with no screen the game hides it).
 *
 * The file is written directly, with nothing but the JDK: one palette of 255
 * colours for the whole animation, chosen from all the frames, and for every
 * frame after the first only the rectangle that changed, with the pixels
 * inside it that did not change left transparent. A scene with a still
 * camera stays small that way.
 */
public final class DemoGif {
	private static final int TRANSPARENT = 255;

	public static void main(String[] args) throws IOException {
		if (args.length < 2) {
			System.err.println("usage: java DemoGif.java <instance directory> <output.gif> [--from N] [--to N] [--hold MS] [--cursor-scale S]");
			System.exit(2);
		}
		Path instance = Path.of(args[0]);
		Path output = Path.of(args[1]);
		int from = 0;
		int to = Integer.MAX_VALUE;
		int holdMillis = 1800;
		double cursorScale = 1.25;
		for (int i = 2; i + 1 < args.length; i += 2) {
			switch (args[i]) {
				case "--from" -> from = Integer.parseInt(args[i + 1]);
				case "--to" -> to = Integer.parseInt(args[i + 1]);
				case "--hold" -> holdMillis = Integer.parseInt(args[i + 1]);
				case "--cursor-scale" -> cursorScale = Double.parseDouble(args[i + 1]);
				default -> throw new IllegalArgumentException("unknown option " + args[i]);
			}
		}

		List<Frame> frames = new ArrayList<>();
		double windowWidth = 0;
		double windowHeight = 0;
		for (String line : Files.readAllLines(instance.resolve("xat-demo.txt"), StandardCharsets.UTF_8)) {
			if (line.startsWith("window=")) {
				String[] size = line.substring(7).split("x");
				windowWidth = Double.parseDouble(size[0]);
				windowHeight = Double.parseDouble(size[1]);
			} else if (line.startsWith("frame=")) {
				String[] parts = line.substring(6).split(" ");
				frames.add(new Frame(instance.resolve("screenshots").resolve(parts[0]).toFile(), Long.parseLong(parts[1]),
						!parts[2].equals("NONE"), Double.parseDouble(parts[3]), Double.parseDouble(parts[4])));
			}
		}
		frames = new ArrayList<>(frames.subList(Math.max(0, from), Math.min(frames.size(), to == Integer.MAX_VALUE ? to : to + 1)));
		if (frames.isEmpty()) {
			throw new IOException("no frames listed in " + instance.resolve("xat-demo.txt"));
		}

		// First pass: every colour that occurs, so one palette can serve all frames.
		Palette.Builder builder = new Palette.Builder();
		int width = 0;
		int height = 0;
		for (Frame frame : frames) {
			int[] pixels = frame.load(windowWidth, windowHeight, cursorScale);
			width = frame.width;
			height = frame.height;
			builder.add(pixels);
		}
		Palette palette = builder.build(TRANSPARENT);

		// Second pass: map, compare with the frame before, write what changed.
		try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(output))) {
			Gif gif = new Gif(out, width, height, palette.rgb);
			byte[] previous = null;
			double owedCentis = 0;
			for (int i = 0; i < frames.size(); i++) {
				Frame frame = frames.get(i);
				int[] pixels = frame.load(windowWidth, windowHeight, cursorScale);
				if (frame.width != width || frame.height != height) {
					throw new IOException(frame.file + " is not " + width + "x" + height);
				}
				byte[] indexed = palette.map(pixels);
				// GIF counts time in hundredths of a second; carry the remainder so the animation keeps real time.
				long millis = i + 1 < frames.size() ? frames.get(i + 1).millis - frame.millis : holdMillis;
				owedCentis += millis / 10.0;
				int centis = Math.max(2, (int) Math.round(owedCentis));
				owedCentis -= centis;
				gif.frame(indexed, previous, centis);
				previous = indexed;
			}
			gif.end();
		}
		long span = frames.get(frames.size() - 1).millis - frames.get(0).millis;
		System.out.printf("%s: %d frames, %dx%d, %.1f s, %.2f MB%n", output, frames.size(), width, height, span / 1000.0,
				Files.size(output) / 1_048_576.0);
	}

	// ---- one recorded frame ---------------------------------------------------------------

	private static final class Frame {
		final File file;
		final long millis;
		final boolean cursorShown;
		final double cursorX;
		final double cursorY;
		int width;
		int height;

		Frame(File file, long millis, boolean cursorShown, double cursorX, double cursorY) {
			this.file = file;
			this.millis = millis;
			this.cursorShown = cursorShown;
			this.cursorX = cursorX;
			this.cursorY = cursorY;
		}

		/** The picture as RGB, with the pointer drawn in where the game had it. */
		int[] load(double windowWidth, double windowHeight, double cursorScale) throws IOException {
			BufferedImage read = ImageIO.read(file);
			if (read == null) {
				throw new IOException("cannot read " + file);
			}
			width = read.getWidth();
			height = read.getHeight();
			BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
			Graphics2D g = image.createGraphics();
			g.drawImage(read, 0, 0, null);
			if (cursorShown) {
				// Cursor positions are in window coordinates; the picture is the framebuffer.
				double sx = windowWidth > 0 ? width / windowWidth : 1;
				double sy = windowHeight > 0 ? height / windowHeight : 1;
				drawPointer(g, cursorX * sx, cursorY * sy, cursorScale);
			}
			g.dispose();
			return image.getRGB(0, 0, width, height, null, 0, width);
		}
	}

	/** The usual arrow: white with a black edge, its tip at the given point. */
	private static void drawPointer(Graphics2D g, double x, double y, double scale) {
		double[][] outline = {{0, 0}, {0, 16.5}, {3.9, 12.8}, {6.9, 19.6}, {9.6, 18.4}, {6.7, 11.8}, {12, 11.8}};
		Path2D.Double arrow = new Path2D.Double();
		arrow.moveTo(outline[0][0], outline[0][1]);
		for (int i = 1; i < outline.length; i++) {
			arrow.lineTo(outline[i][0], outline[i][1]);
		}
		arrow.closePath();
		AffineTransform saved = g.getTransform();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		g.translate(x, y);
		g.scale(scale, scale);
		g.setColor(Color.WHITE);
		g.fill(arrow);
		g.setColor(Color.BLACK);
		g.setStroke(new BasicStroke(1.1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(arrow);
		g.setTransform(saved);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
	}

	// ---- colours -----------------------------------------------------------------------------

	/** A fixed set of colours and the nearest one for any other. */
	private static final class Palette {
		/** Colours are counted in cells of 5 bits a channel. */
		private static final int CELLS = 1 << 15;

		final int[] rgb;
		private final byte[] nearest = new byte[CELLS];
		private final boolean[] known = new boolean[CELLS];

		private Palette(int[] rgb) {
			this.rgb = rgb;
		}

		private static int cell(int pixel) {
			return ((pixel >> 9) & 0x7C00) | ((pixel >> 6) & 0x03E0) | ((pixel >> 3) & 0x001F);
		}

		byte[] map(int[] pixels) {
			byte[] out = new byte[pixels.length];
			for (int i = 0; i < pixels.length; i++) {
				int cell = cell(pixels[i]);
				if (!known[cell]) {
					// The middle of the cell stands for every colour in it, so that a
					// colour always maps the same way and still frames compare equal.
					int r = ((cell >> 10) & 31) * 8 + 4;
					int g = ((cell >> 5) & 31) * 8 + 4;
					int b = (cell & 31) * 8 + 4;
					nearest[cell] = (byte) closest(rgb, r, g, b);
					known[cell] = true;
				}
				out[i] = nearest[cell];
			}
			return out;
		}

		private static int closest(int[] colours, int r, int g, int b) {
			int best = 0;
			long bestDistance = Long.MAX_VALUE;
			for (int i = 0; i < colours.length; i++) {
				int dr = ((colours[i] >> 16) & 255) - r;
				int dg = ((colours[i] >> 8) & 255) - g;
				int db = (colours[i] & 255) - b;
				// The eye is most sensitive to green and least to blue.
				long distance = 3L * dr * dr + 6L * dg * dg + (long) db * db;
				if (distance < bestDistance) {
					bestDistance = distance;
					best = i;
				}
			}
			return best;
		}

		/** Counts colours, then picks the set: median cut for a start, a few rounds of k-means to settle it. */
		static final class Builder {
			private final long[] count = new long[CELLS];
			private final long[] red = new long[CELLS];
			private final long[] green = new long[CELLS];
			private final long[] blue = new long[CELLS];

			void add(int[] pixels) {
				for (int pixel : pixels) {
					int cell = cell(pixel);
					count[cell]++;
					red[cell] += (pixel >> 16) & 255;
					green[cell] += (pixel >> 8) & 255;
					blue[cell] += pixel & 255;
				}
			}

			Palette build(int size) {
				int used = 0;
				for (long c : count) {
					if (c > 0) {
						used++;
					}
				}
				int[] cells = new int[used];
				for (int cell = 0, n = 0; cell < CELLS; cell++) {
					if (count[cell] > 0) {
						cells[n++] = cell;
					}
				}
				// The weight of a cell grows slower than its count, so the few
				// pixels of an item or a heart are not drowned by sky and grass.
				double[] weight = new double[CELLS];
				for (int cell : cells) {
					weight[cell] = Math.sqrt(count[cell]);
				}

				List<int[]> boxes = new ArrayList<>();
				boxes.add(cells);
				while (boxes.size() < size) {
					int widest = -1;
					double widestSpread = 0;
					int widestAxis = 0;
					for (int i = 0; i < boxes.size(); i++) {
						int[] box = boxes.get(i);
						if (box.length < 2) {
							continue;
						}
						for (int axis = 0; axis < 3; axis++) {
							double spread = spread(box, axis, weight);
							if (spread > widestSpread) {
								widestSpread = spread;
								widest = i;
								widestAxis = axis;
							}
						}
					}
					if (widest < 0) {
						break;
					}
					int[] box = boxes.remove(widest);
					int axis = widestAxis;
					Integer[] sorted = new Integer[box.length];
					for (int i = 0; i < box.length; i++) {
						sorted[i] = box[i];
					}
					Arrays.sort(sorted, (a, b) -> Double.compare(channel(a, axis), channel(b, axis)));
					double total = 0;
					for (int cell : box) {
						total += weight[cell];
					}
					double running = 0;
					int cut = 1;
					for (int i = 0; i < sorted.length - 1; i++) {
						running += weight[sorted[i]];
						cut = i + 1;
						if (running >= total / 2) {
							break;
						}
					}
					int[] low = new int[cut];
					int[] high = new int[sorted.length - cut];
					for (int i = 0; i < sorted.length; i++) {
						if (i < cut) {
							low[i] = sorted[i];
						} else {
							high[i - cut] = sorted[i];
						}
					}
					boxes.add(low);
					boxes.add(high);
				}

				int[] colours = new int[boxes.size()];
				for (int i = 0; i < colours.length; i++) {
					colours[i] = mean(boxes.get(i), weight);
				}
				for (int round = 0; round < 6; round++) {
					List<List<Integer>> groups = new ArrayList<>();
					for (int i = 0; i < colours.length; i++) {
						groups.add(new ArrayList<>());
					}
					for (int cell : cells) {
						int mean = mean(new int[] {cell}, weight);
						groups.get(closest(colours, (mean >> 16) & 255, (mean >> 8) & 255, mean & 255)).add(cell);
					}
					for (int i = 0; i < colours.length; i++) {
						List<Integer> group = groups.get(i);
						if (!group.isEmpty()) {
							colours[i] = mean(group.stream().mapToInt(Integer::intValue).toArray(), weight);
						}
					}
				}
				return new Palette(colours);
			}

			private double channel(int cell, int axis) {
				long sum = axis == 0 ? red[cell] : axis == 1 ? green[cell] : blue[cell];
				return sum / (double) count[cell];
			}

			/** Weighted variance of a box along one channel, times its weight: how much splitting it would gain. */
			private double spread(int[] box, int axis, double[] weight) {
				double total = 0;
				double sum = 0;
				double squares = 0;
				for (int cell : box) {
					double value = channel(cell, axis);
					total += weight[cell];
					sum += weight[cell] * value;
					squares += weight[cell] * value * value;
				}
				double scale = axis == 0 ? 3 : axis == 1 ? 6 : 1;
				return scale * (squares - sum * sum / total);
			}

			private int mean(int[] box, double[] weight) {
				double total = 0;
				double r = 0;
				double g = 0;
				double b = 0;
				for (int cell : box) {
					total += weight[cell];
					r += weight[cell] * red[cell] / count[cell];
					g += weight[cell] * green[cell] / count[cell];
					b += weight[cell] * blue[cell] / count[cell];
				}
				return ((int) Math.round(r / total) << 16) | ((int) Math.round(g / total) << 8) | (int) Math.round(b / total);
			}
		}
	}

	// ---- the file ----------------------------------------------------------------------------

	/** A GIF89a writer for frames that share one colour table. */
	private static final class Gif {
		private final OutputStream out;
		private final int width;
		private final int height;

		Gif(OutputStream out, int width, int height, int[] colours) throws IOException {
			this.out = out;
			this.width = width;
			this.height = height;
			out.write("GIF89a".getBytes(StandardCharsets.US_ASCII));
			writeShort(width);
			writeShort(height);
			out.write(0xF7); // a global table of 256 colours, 8 bits each
			out.write(0);
			out.write(0);
			for (int i = 0; i < 256; i++) {
				int colour = i < colours.length ? colours[i] : 0;
				out.write((colour >> 16) & 255);
				out.write((colour >> 8) & 255);
				out.write(colour & 255);
			}
			// Loop for ever.
			out.write(new byte[] {0x21, (byte) 0xFF, 0x0B});
			out.write("NETSCAPE2.0".getBytes(StandardCharsets.US_ASCII));
			out.write(new byte[] {0x03, 0x01, 0x00, 0x00, 0x00});
		}

		/** Writes one frame: all of it when there is no frame before, otherwise only what differs. */
		void frame(byte[] pixels, byte[] previous, int centis) throws IOException {
			int left = 0;
			int top = 0;
			int right = width - 1;
			int bottom = height - 1;
			byte[] data = pixels;
			boolean transparent = false;
			if (previous != null) {
				left = width;
				top = height;
				right = -1;
				bottom = -1;
				for (int y = 0; y < height; y++) {
					for (int x = 0; x < width; x++) {
						if (pixels[y * width + x] != previous[y * width + x]) {
							left = Math.min(left, x);
							right = Math.max(right, x);
							top = Math.min(top, y);
							bottom = Math.max(bottom, y);
						}
					}
				}
				if (right < 0) {
					// Nothing changed. A frame cannot be empty, so repeat one pixel.
					left = top = right = bottom = 0;
				}
				int w = right - left + 1;
				int h = bottom - top + 1;
				data = new byte[w * h];
				for (int y = 0; y < h; y++) {
					for (int x = 0; x < w; x++) {
						int at = (top + y) * width + left + x;
						data[y * w + x] = pixels[at] == previous[at] ? (byte) TRANSPARENT : pixels[at];
					}
				}
				transparent = true;
			}
			out.write(new byte[] {0x21, (byte) 0xF9, 0x04});
			out.write(0x04 | (transparent ? 1 : 0)); // leave the frame in place for the next one to draw over
			writeShort(centis);
			out.write(TRANSPARENT);
			out.write(0);
			out.write(0x2C);
			writeShort(left);
			writeShort(top);
			writeShort(right - left + 1);
			writeShort(bottom - top + 1);
			out.write(0);
			compress(data);
		}

		void end() throws IOException {
			out.write(0x3B);
		}

		private void writeShort(int value) throws IOException {
			out.write(value & 255);
			out.write((value >> 8) & 255);
		}

		// LZW as GIF wants it: 8-bit symbols, codes from 9 to 12 bits, the table
		// thrown away when it is full.
		private static final int CLEAR = 256;
		private static final int END = 257;
		private final int[] table = new int[4096 << 8];
		private int generation;

		private void compress(byte[] data) throws IOException {
			ByteArrayOutputStream packed = new ByteArrayOutputStream(data.length / 2 + 16);
			int codeSize = 9;
			int next = 258;
			long buffer = 0;
			int bits = 0;
			generation++;

			buffer |= (long) CLEAR << bits;
			bits += codeSize;
			int prefix = data[0] & 255;
			for (int i = 1; i <= data.length; i++) {
				int key = 0;
				if (i < data.length) {
					int symbol = data[i] & 255;
					key = (prefix << 8) | symbol;
					int entry = table[key];
					if (entry >>> 12 == generation) {
						prefix = entry & 0xFFF;
						continue;
					}
				}
				buffer |= (long) prefix << bits;
				bits += codeSize;
				while (bits >= 8) {
					packed.write((int) (buffer & 255));
					buffer >>>= 8;
					bits -= 8;
				}
				if (next < 4096) {
					if (i < data.length) {
						table[key] = (generation << 12) | next;
					}
					next++;
					// The reader learns each code one step later than the writer, hence "greater than".
					if (next > (1 << codeSize) && codeSize < 12) {
						codeSize++;
					}
				} else if (i < data.length) {
					buffer |= (long) CLEAR << bits;
					bits += codeSize;
					while (bits >= 8) {
						packed.write((int) (buffer & 255));
						buffer >>>= 8;
						bits -= 8;
					}
					generation++;
					codeSize = 9;
					next = 258;
				}
				if (i < data.length) {
					prefix = data[i] & 255;
				}
			}
			buffer |= (long) END << bits;
			bits += codeSize;
			while (bits > 0) {
				packed.write((int) (buffer & 255));
				buffer >>>= 8;
				bits -= 8;
			}

			out.write(8);
			byte[] bytes = packed.toByteArray();
			for (int at = 0; at < bytes.length; at += 255) {
				int length = Math.min(255, bytes.length - at);
				out.write(length);
				out.write(bytes, at, length);
			}
			out.write(0);
		}
	}
}
