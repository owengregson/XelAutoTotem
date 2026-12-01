package me.vexmc.xelautototem.kernel.mouse;

import me.vexmc.xelautototem.kernel.config.Choices.UserInput;
import me.vexmc.xelautototem.kernel.util.Vec2;

/**
 * Plays a {@link MousePath} against the real cursor, one frame at a time.
 *
 * The path says where the cursor should be; the real cursor is also being
 * pushed around by the player's hand. Each frame this works out what the
 * player did since the last one, and the configured policy decides what
 * becomes of it:
 *
 * <ul>
 * <li>{@link UserInput#OVERRIDE}: thrown away.</li>
 * <li>{@link UserInput#BLEND}: added on top of the path as an offset that
 * decays over a fraction of a second, so the cursor visibly takes the knock
 * and then steers back onto its line.</li>
 * <li>{@link UserInput#YIELD}: tallied, and once the player has clearly taken
 * the mouse the driver stops and reports it.</li>
 * </ul>
 *
 * <h2>Telling the player's movement from our own</h2>
 *
 * The game does not report the cursor where it was just put. A new position
 * travels through the operating system and the game's event queue first, so
 * what the game reports this frame is where the cursor was put one or two
 * frames ago. Comparing the reported position with the latest one written
 * would therefore see "movement" on every frame of an ordinary path.
 *
 * So the driver remembers the last few positions it wrote. If the reported
 * position is one of them, the player did nothing, and how far back the match
 * lies is the current delay. If it matches none, the player moved the mouse,
 * and the displacement is measured from the position written that many frames
 * ago.
 *
 * Positions are rounded to whole pixels before they are written, which is
 * what a mouse produces and what the operating system would do anyway, and it
 * makes that comparison exact.
 */
public final class CursorDriver {
	/** Time constant of the decay of a blended nudge. */
	private static final double BLEND_DECAY_MS = 80;
	/** A nudge can never drag the cursor further than this from its path. */
	private static final double MAX_OFFSET = 160;
	/** The movement is over once a blended offset has decayed below this. */
	private static final double SETTLED = 0.6;
	/** How many written positions are remembered. Covers a delay of several frames. */
	private static final int MEMORY = 8;
	/** A reported position this close to a written one is that written one. */
	private static final double SAME = 0.75;

	private final MousePath path;
	private final UserInput policy;
	private final double yieldDistance;

	private final Vec2[] written = new Vec2[MEMORY];
	private int writes;
	private int delay = 1;
	private double lastElapsed;
	private Vec2 offset = Vec2.ZERO;
	private double userTravel;
	private boolean yielded;
	private boolean finished;

	/**
	 * @param yieldDistance how far the player must move the mouse, in total, before {@link UserInput#YIELD} lets go
	 */
	public CursorDriver(MousePath path, UserInput policy, double yieldDistance) {
		this.path = path;
		this.policy = policy;
		this.yieldDistance = yieldDistance;
	}

	public MousePath path() {
		return path;
	}

	/**
	 * Advances to {@code elapsedMs} after the start of the movement.
	 *
	 * @param reported where the game says the cursor is right now
	 * @return where to put the cursor, or null when it should be left alone (the player has taken over)
	 */
	public Vec2 update(double elapsedMs, Vec2 reported) {
		if (yielded) {
			return null;
		}
		double dt = Math.max(0, elapsedMs - lastElapsed);
		lastElapsed = elapsedMs;

		if (writes == 0) {
			// Where the cursor starts counts as the first position "written", so
			// the frames before our own writes show up are not taken for movement.
			remember(reported);
		}
		Vec2 moved = playerMovement(reported);
		if (moved != null) {
			switch (policy) {
				case BLEND:
					offset = offset.plus(moved);
					if (offset.length() > MAX_OFFSET) {
						offset = offset.normalized().times(MAX_OFFSET);
					}
					break;
				case YIELD:
					userTravel += moved.length();
					if (userTravel >= yieldDistance) {
						yielded = true;
						return null;
					}
					break;
				case OVERRIDE:
				default:
					break;
			}
		}
		if (policy == UserInput.BLEND && dt > 0) {
			offset = offset.times(Math.exp(-dt / BLEND_DECAY_MS));
		}

		boolean pathDone = elapsedMs >= path.duration();
		if (pathDone && offset.length() < SETTLED) {
			offset = Vec2.ZERO;
			finished = true;
		}
		Vec2 wanted = path.at(elapsedMs).plus(offset);
		Vec2 put = new Vec2(Math.rint(wanted.x()), Math.rint(wanted.y()));
		remember(put);
		return put;
	}

	/**
	 * What the player's hand did, or null if nothing.
	 *
	 * Searches the remembered positions from the newest back. A match means
	 * the report is simply an older write arriving, and tells us the delay.
	 */
	private Vec2 playerMovement(Vec2 reported) {
		int known = Math.min(writes, MEMORY);
		for (int back = 1; back <= known; back++) {
			Vec2 candidate = written[(writes - back) % MEMORY];
			if (Math.abs(reported.x() - candidate.x()) < SAME && Math.abs(reported.y() - candidate.y()) < SAME) {
				delay = back;
				return null;
			}
		}
		Vec2 basis = written[(writes - Math.min(delay, known)) % MEMORY];
		Vec2 moved = reported.minus(basis);
		return moved.length() < 1 ? null : moved;
	}

	private void remember(Vec2 position) {
		written[writes % MEMORY] = position;
		writes++;
	}

	/** True once the cursor has come to rest on the path's end point. */
	public boolean finished() {
		return finished;
	}

	/** True when the player took the mouse under {@link UserInput#YIELD}. */
	public boolean yielded() {
		return yielded;
	}
}
