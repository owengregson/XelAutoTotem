package me.vexmc.xelautototem.kernel.ui;

import java.util.ArrayList;
import java.util.List;

import me.vexmc.xelautototem.kernel.config.Settings;
import me.vexmc.xelautototem.kernel.mouse.MousePath;
import me.vexmc.xelautototem.kernel.mouse.MousePlanner;
import me.vexmc.xelautototem.kernel.mouse.MouseProfile;
import me.vexmc.xelautototem.kernel.port.Canvas;
import me.vexmc.xelautototem.kernel.util.Rect;
import me.vexmc.xelautototem.kernel.util.Rng;
import me.vexmc.xelautototem.kernel.util.Vec2;

/**
 * A live demonstration of the mouse settings: a small inventory grid with a
 * cursor that keeps travelling from the middle to a random slot, using the
 * very planner the engine uses and the settings as they are right now.
 *
 * The movement is simulated at four times the drawn resolution, where a slot
 * is about as many units wide as a real slot is pixels, so curvature, tremor
 * and travel time are what the player will get in game. It then plays in real
 * time.
 */
final class PathPreview {
	/** Simulation units per drawn pixel. */
	private static final double FINE = 4;
	private static final int COLUMNS = 9;
	private static final int ROWS = 4;
	private static final double REST_MS = 420;
	private static final int TRAIL = 90;

	private final Rng rng = Rng.seededFromClock();
	private MousePath path;
	private Settings plannedWith;
	private double startedAt;
	private int targetColumn;
	private int targetRow;
	private final List<Vec2> trail = new ArrayList<>();
	private int lastWidth = -1;

	/**
	 * Draws the preview into the given rectangle.
	 *
	 * @param nowMs a monotonic clock in milliseconds
	 */
	void render(Canvas canvas, int x, int y, int width, int height, Settings settings, double nowMs) {
		// The grid: nine columns, three rows and a hotbar, like the real thing.
		int cell = Math.max(4, Math.min((width - 8) / COLUMNS, (height - 22) / ROWS));
		int gridWidth = cell * COLUMNS;
		int gridHeight = cell * ROWS + 3;
		int gridX = x + (width - gridWidth) / 2;
		int gridY = y + height - gridHeight - 3;

		for (int row = 0; row < ROWS; row++) {
			for (int column = 0; column < COLUMNS; column++) {
				int cx = gridX + column * cell;
				int cy = gridY + row * cell + (row == ROWS - 1 ? 3 : 0);
				boolean isTarget = path != null && column == targetColumn && row == targetRow;
				canvas.fill(cx, cy, cell - 1, cell - 1, isTarget ? Theme.ACCENT_DIM : Theme.TRACK);
			}
		}

		if (path == null || plannedWith != settings || width != lastWidth
				|| nowMs - startedAt > path.duration() + REST_MS) {
			replan(settings, x, y, width, gridX, gridY, cell, nowMs);
			lastWidth = width;
		}

		double elapsed = nowMs - startedAt;
		Vec2 fine = path.at(elapsed);
		Vec2 drawn = new Vec2(fine.x() / FINE, fine.y() / FINE);
		if (elapsed <= path.duration() && (trail.isEmpty() || trail.get(trail.size() - 1).distanceTo(drawn) >= 1)) {
			trail.add(drawn);
			if (trail.size() > TRAIL) {
				trail.remove(0);
			}
		}

		canvas.clip(x, y, width, height);
		for (int i = 0; i < trail.size(); i++) {
			Vec2 point = trail.get(i);
			int alpha = 40 + 180 * (i + 1) / trail.size();
			canvas.fill((int) Math.round(point.x()), (int) Math.round(point.y()), 1, 1, Theme.alpha(Theme.ACCENT, alpha));
		}
		int px = (int) Math.round(drawn.x());
		int py = (int) Math.round(drawn.y());
		// A small arrow-ish cursor: bright core with a dark rim so it reads on any cell.
		canvas.fill(px - 1, py - 1, 4, 4, 0xFF000000);
		canvas.fill(px, py, 2, 2, Theme.KNOB);
		canvas.unclip();

		String time = path.duration() <= 0 ? "instant" : Math.round(path.duration()) + " ms";
		canvas.text(time, x + 2, y + 2, Theme.TEXT_SOFT, false);
	}

	private void replan(Settings settings, int x, int y, int width, int gridX, int gridY, int cell, double nowMs) {
		targetColumn = rng.intBetween(0, COLUMNS - 1);
		targetRow = rng.intBetween(0, ROWS - 1);
		int cx = gridX + targetColumn * cell;
		int cy = gridY + targetRow * cell + (targetRow == ROWS - 1 ? 3 : 0);
		Rect slot = new Rect(cx * FINE, cy * FINE, (cell - 1) * FINE, (cell - 1) * FINE);
		// The game puts the cursor in the middle of the window when a screen opens.
		Vec2 start = new Vec2((x + width / 2.0) * FINE, (y + 9) * FINE);
		path = MousePlanner.plan(start, slot, MouseProfile.from(settings), rng.fork());
		plannedWith = settings;
		startedAt = nowMs;
		trail.clear();
	}
}
