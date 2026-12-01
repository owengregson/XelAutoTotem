package xat

/** Minecraft version ordering and seam selection. */
final class Versions {
	private Versions() {}

	/** "26.1" sorts after "1.21.11": compare numerically, part by part. */
	static int compare(String a, String b) {
		def left = parts(a)
		def right = parts(b)
		for (int i = 0; i < Math.max(left.size(), right.size()); i++) {
			int l = i < left.size() ? left[i] : 0
			int r = i < right.size() ? right[i] : 0
			if (l != r) return l <=> r
		}
		return 0
	}

	static List<Integer> parts(String version) {
		version.split('\\.').collect { it as int }
	}

	/**
	 * Picks, for every seam under seamsRoot, the implementation that applies to
	 * one Minecraft version.
	 *
	 * A seam is a directory holding one sub-directory per version at which its
	 * implementation changed, named after the first version it applies to:
	 *
	 *   seams/canvas/1.17.1/   used from 1.17.1 ...
	 *   seams/canvas/1.20/     ... until 1.20 replaced it
	 *   seams/canvas/26.1/
	 *
	 * The newest directory that is not newer than the target wins. A seam with
	 * no directory old enough does not exist for that target.
	 */
	static List<File> selectSeams(File seamsRoot, String minecraft) {
		def chosen = []
		def seams = seamsRoot.listFiles()?.findAll { it.isDirectory() }?.sort { it.name } ?: []
		seams.each { File seam ->
			def candidates = seam.listFiles()
					.findAll { it.isDirectory() && isVersion(it.name) && compare(it.name, minecraft) <= 0 }
					.sort { x, y -> compare(x.name, y.name) }
			if (candidates) chosen << candidates.last()
		}
		return chosen
	}

	static boolean isVersion(String name) {
		name.split('\\.').every { it.isInteger() } && name.contains('.')
	}
}
