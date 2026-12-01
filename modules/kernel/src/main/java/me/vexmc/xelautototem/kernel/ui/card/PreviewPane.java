package me.vexmc.xelautototem.kernel.ui.card;

import java.util.ArrayList;
import java.util.List;

import me.vexmc.xelautototem.kernel.config.Settings;
import me.vexmc.xelautototem.kernel.mouse.MousePath;
import me.vexmc.xelautototem.kernel.mouse.MousePlanner;
import me.vexmc.xelautototem.kernel.mouse.MouseProfile;
import me.vexmc.xelautototem.kernel.util.Rect;
import me.vexmc.xelautototem.kernel.util.Rng;
import me.vexmc.xelautototem.kernel.util.Vec2;

/**
 * The live preview: a small inventory with a cursor that keeps travelling
 * from the middle of the screen to a random slot, leaving a trail.
 *
 * Every trip is planned by the very planner the engine uses, with the
 * settings as they are at that moment, so what moves here is what the cursor
 * will do in game. The movement is worked out on a grid where a slot is as
 * many units wide as a real slot is pixels, which keeps curvature, tremor and
 * travel time true to life, and is then drawn at whatever size the pane has.
 */
final class PreviewPane {
	private static final int COLUMNS = 9;
	private static final int ROWS = 4;
	/** Width of a real inventory slot in pixels at the commonest GUI scale. */
	private static final double REAL_SLOT = 36;
	/** How long the cursor rests on the slot before the next trip. */
	private static final double REST_MS = 520;
	/** How long the old trail takes to fade once a trip is over. */
	private static final double FADE_MS = 260;

	private final Rng rng = Rng.seededFromClock();
	private final List<Vec2> trail = new ArrayList<>();
	private MousePath path;
	private Settings plannedWith;
	private double plannedCell;
	private double startedAt;
	private int targetColumn;
	private int targetRow;

	/** Travel time of the trip on show, in milliseconds, or 0 before the first. */
	double durationMs() {
		return path == null ? 0 : path.duration();
	}

	/**
	 * Draws the preview into a box.
	 *
	 * @param live false when the current settings never move the cursor; the grid is then shown at rest
	 */
	void draw(Painter p, double x, double y, double w, double h, Settings settings, double nowMs, boolean live) {
		double gap = 2;
		double lead = 26;
		double cell = Math.min((w - (COLUMNS - 1) * gap) / COLUMNS, (h - lead - 6 - (ROWS - 1) * gap) / ROWS);
		double gridW = COLUMNS * cell + (COLUMNS - 1) * gap;
		double gridX = x + (w - gridW) / 2;
		double gridY = y + lead;
		// The hotbar sits a little apart from the three rows above it, as in the game.
		double hotbarGap = 6;

		if (live && (path == null || plannedWith != settings || plannedCell != cell
				|| nowMs - startedAt > path.duration() + REST_MS)) {
			plan(settings, x + w / 2, y + 6, gridX, gridY, cell, gap, hotbarGap, nowMs);
		}
		double elapsed = nowMs - startedAt;
		boolean arrived = live && path != null && elapsed >= path.duration();

		for (int row = 0; row < ROWS; row++) {
			for (int column = 0; column < COLUMNS; column++) {
				double cx = gridX + column * (cell + gap);
				double cy = gridY + row * (cell + gap) + (row == ROWS - 1 ? hotbarGap : 0);
				p.fill(cx, cy, cell, cell, 4, 0x0DFFFFFF);
				if (live && path != null && column == targetColumn && row == targetRow) {
					// The slot lights as the cursor lands on it and stays lit while it rests.
					double lit = arrived ? Math.min(1, (elapsed - path.duration()) / 90) : 0;
					p.fill(cx, cy, cell, cell, 4, Ink.alpha(Ink.GOLD, 0.30 * lit));
					p.border(cx, cy, cell, cell, 4, Ink.alpha(Ink.GOLD, 0.55 * lit), 1);
				}
			}
		}
		if (!live || path == null) {
			return;
		}

		double unit = cell / REAL_SLOT;
		Vec2 fine = path.at(elapsed);
		Vec2 head = new Vec2(fine.x() * unit, fine.y() * unit);
		if (!arrived && (trail.isEmpty() || trail.get(trail.size() - 1).distanceTo(head) >= 0.6)) {
			trail.add(head);
		}

		// Once the cursor has rested, the trail fades out ahead of the next trip.
		double fade = 1;
		double restLeft = path.duration() + REST_MS - elapsed;
		if (restLeft < FADE_MS) {
			fade = Math.max(0, restLeft / FADE_MS);
		}
		int count = trail.size();
		for (int i = 1; i < count; i++) {
			Vec2 a = trail.get(i - 1);
			Vec2 b = trail.get(i);
			double age = i / (double) count;
			p.line(a.x(), a.y(), b.x(), b.y(), Ink.mix(Ink.alpha(Ink.GOLD, 0), Ink.GOLD_LIGHT, age * age * fade), 1.8);
		}

		double scale = Math.max(1, cell / 26);
		p.fill(Glyphs.pointer(head.x(), head.y(), scale), 0xFFFFF8DA);
		p.stroke(Glyphs.pointer(head.x(), head.y(), scale), 0xFF0A0B0C, 1.1);
	}

	private void plan(Settings settings, double startX, double startY, double gridX, double gridY, double cell,
			double gap, double hotbarGap, double nowMs) {
		targetColumn = rng.intBetween(0, COLUMNS - 1);
		targetRow = rng.intBetween(0, ROWS - 1);
		double unit = cell / REAL_SLOT;
		double cx = gridX + targetColumn * (cell + gap);
		double cy = gridY + targetRow * (cell + gap) + (targetRow == ROWS - 1 ? hotbarGap : 0);
		Rect slot = new Rect(cx / unit, cy / unit, cell / unit, cell / unit);
		// The game puts the cursor in the middle of the window when a screen opens.
		Vec2 start = new Vec2(startX / unit, startY / unit);
		path = MousePlanner.plan(start, slot, MouseProfile.from(settings), rng.fork());
		plannedWith = settings;
		plannedCell = cell;
		startedAt = nowMs;
		trail.clear();
	}
}
