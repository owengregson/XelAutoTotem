package me.vexmc.xelautototem.kernel.engine;

import java.util.ArrayList;
import java.util.List;

import me.vexmc.xelautototem.kernel.config.Options;
import me.vexmc.xelautototem.kernel.config.Settings;
import me.vexmc.xelautototem.kernel.mouse.CursorDriver;
import me.vexmc.xelautototem.kernel.mouse.MousePath;
import me.vexmc.xelautototem.kernel.mouse.MousePlanner;
import me.vexmc.xelautototem.kernel.mouse.MouseProfile;
import me.vexmc.xelautototem.kernel.port.GamePort;
import me.vexmc.xelautototem.kernel.port.GamePort.Item;
import me.vexmc.xelautototem.kernel.port.GamePort.Screen;
import me.vexmc.xelautototem.kernel.port.SlotBox;
import me.vexmc.xelautototem.kernel.util.Rng;
import me.vexmc.xelautototem.kernel.util.Vec2;

/**
 * One attempt at a goal: an ordered list of small steps, each of which is
 * something a player's hands could do, with the pauses between them.
 *
 * A plan is driven from two places. {@link #run(boolean)} is called with
 * {@code true} once per game tick and with {@code false} once per rendered
 * frame. Steps that the game itself only ever processes on a tick (changing
 * the held slot, the swap-hands key outside a screen) wait for a tick call;
 * cursor movement and input inside a screen run per frame, which is where the
 * game handles them for a real player too.
 *
 * Every step re-checks the world before acting. If something is no longer as
 * the plan assumed (the screen closed, the totem moved, the player took the
 * mouse) the plan aborts and the engine decides what to do next. A plan never
 * presses on blindly.
 */
final class Plan {
	enum Outcome {
		/** The step is finished; move on. */
		DONE,
		/** Call again later. */
		WAIT,
		/** The plan cannot continue. The reason is in {@link Run#abortReason}. */
		ABORT
	}

	enum State {
		RUNNING, FINISHED, ABORTED
	}

	private final List<Step> steps;
	private final Run run;
	private final String name;
	private int index;
	private State state = State.RUNNING;

	Plan(String name, List<Step> steps, Run run) {
		this.name = name;
		this.steps = steps;
		this.run = run;
	}

	String name() {
		return name;
	}

	Run context() {
		return run;
	}

	State state() {
		return state;
	}

	/** The step currently waiting, for the debug overlay. */
	String currentStep() {
		return index < steps.size() ? steps.get(index).describe() : "done";
	}

	int stepCount() {
		return steps.size();
	}

	State run(boolean isTick) {
		if (state != State.RUNNING) {
			return state;
		}
		if (isTick) {
			run.tick++;
		}
		// Several steps may complete in one call (a finished pause followed by a
		// key press), but a tick-bound step consumes the tick it ran on.
		boolean tickAvailable = isTick;
		while (index < steps.size()) {
			Step step = steps.get(index);
			if (step.tickBound() && !tickAvailable) {
				return state;
			}
			Outcome outcome = step.run(run, isTick);
			if (outcome == Outcome.WAIT) {
				return state;
			}
			if (outcome == Outcome.ABORT) {
				state = State.ABORTED;
				return state;
			}
			if (step.tickBound()) {
				tickAvailable = false;
			}
			index++;
		}
		state = State.FINISHED;
		return state;
	}

	/** Sum of all pauses in milliseconds. */
	double pauseTotal() {
		double total = 0;
		for (Step step : steps) {
			if (step instanceof Pause) {
				total += ((Pause) step).millis;
			}
		}
		return total;
	}

	/** Shortens every pause by the same factor. */
	void scalePauses(double factor) {
		for (Step step : steps) {
			if (step instanceof Pause) {
				((Pause) step).millis *= factor;
			}
		}
	}

	// ---- shared state of one plan ---------------------------------------------

	/** What the steps of one plan know and share. */
	static final class Run {
		final GamePort game;
		final Settings settings;
		final Rng rng;

		/** Ticks seen by this plan. */
		long tick;
		/** Set when the plan opened the inventory itself, so it knows to close it. */
		boolean openedInventory;
		/** The slot the cursor was last sent to. Null when an optional pointing step found nothing. */
		SlotBox target;
		/** Inventory index the off hand's previous content ends up at, or -1. */
		int sourceIndex = -1;
		/** Held slot before the plan changed it, or -1 if it has not. */
		int previousSlot = -1;
		/** The hotbar slot the plan selected, or -1. */
		int selectedSlot = -1;
		long selectTick = -1;
		String abortReason;
		/** True when the abort was the player taking the mouse. */
		boolean yielded;
		/** True while this plan has the player's mouse shut out. */
		boolean capturing;
		/** Where the cursor was last put, for holding it there. */
		Vec2 lastPut;

		Run(GamePort game, Settings settings, Rng rng) {
			this.game = game;
			this.settings = settings;
			this.rng = rng;
		}

		double millisSince(long nanos) {
			return (game.nanoTime() - nanos) / 1_000_000.0;
		}

		/** Asks for the mouse capture, if the player wants one. Called every frame it is needed. */
		void capture() {
			if (settings.get(Options.MOUSE_CAPTURE)) {
				game.captureMouse(true);
				capturing = true;
			}
		}

		/** Gives the mouse back. */
		void release() {
			if (capturing) {
				game.captureMouse(false);
				capturing = false;
			}
		}

		Outcome abort(String reason) {
			abortReason = reason;
			return Outcome.ABORT;
		}

		SlotBox slot(int screenSlot) {
			for (SlotBox box : game.slots()) {
				if (box.screenSlot() == screenSlot) {
					return box;
				}
			}
			return null;
		}
	}

	// ---- steps ----------------------------------------------------------------

	abstract static class Step {
		/** True for steps the game only processes on a tick. */
		boolean tickBound() {
			return false;
		}

		abstract Outcome run(Run run, boolean isTick);

		abstract String describe();
	}

	/** Chooses the slot a pointing step goes to, at the moment it starts. */
	interface Selector {
		SlotBox pick(Run run, List<SlotBox> slots);
	}

	/** Does nothing for a while. */
	static final class Pause extends Step {
		double millis;
		private long started = Long.MIN_VALUE;

		Pause(double millis) {
			this.millis = millis;
		}

		@Override
		Outcome run(Run run, boolean isTick) {
			if (millis <= 0) {
				return Outcome.DONE;
			}
			if (started == Long.MIN_VALUE) {
				started = run.game.nanoTime();
			}
			return run.millisSince(started) >= millis ? Outcome.DONE : Outcome.WAIT;
		}

		@Override
		String describe() {
			return "pause " + Math.round(millis) + " ms";
		}
	}

	/** Holds a hotbar slot. */
	static final class Select extends Step {
		private final int slot;

		Select(int slot) {
			this.slot = slot;
		}

		@Override
		boolean tickBound() {
			return true;
		}

		@Override
		Outcome run(Run run, boolean isTick) {
			if (run.game.screen() != Screen.NONE) {
				return run.abort("a screen opened");
			}
			if (run.previousSlot < 0) {
				run.previousSlot = run.game.selectedSlot();
			}
			run.selectedSlot = slot;
			if (run.game.selectedSlot() != slot) {
				run.game.selectSlot(slot);
				// The game tells the server about a slot change at the start of the
				// next tick, so the swap must not go out before then.
				run.selectTick = run.tick;
			}
			return Outcome.DONE;
		}

		@Override
		String describe() {
			return "select slot " + (slot + 1);
		}
	}

	/** Presses swap-hands in the world. */
	static final class SwapHands extends Step {
		private final Item expected;
		private final String expectedKey;

		/**
		 * @param expected    what the held slot must contain for the swap to make sense
		 * @param expectedKey when not null, the exact item the held slot must contain
		 */
		SwapHands(Item expected, String expectedKey) {
			this.expected = expected;
			this.expectedKey = expectedKey;
		}

		@Override
		boolean tickBound() {
			return true;
		}

		@Override
		Outcome run(Run run, boolean isTick) {
			GamePort game = run.game;
			if (game.screen() != Screen.NONE) {
				return run.abort("a screen opened");
			}
			if (run.selectTick >= run.tick) {
				return Outcome.WAIT;
			}
			int held = game.selectedSlot();
			if (run.selectedSlot >= 0 && held != run.selectedSlot) {
				return run.abort("the held slot changed");
			}
			if (game.itemAt(held) != expected || (expectedKey != null && !expectedKey.equals(game.itemKey(held)))) {
				return run.abort("the held item changed");
			}
			run.sourceIndex = held;
			game.swapHands();
			return Outcome.DONE;
		}

		@Override
		String describe() {
			return "swap hands";
		}
	}

	/** Goes back to the slot held before {@link Select}, unless the player has moved on. */
	static final class SelectBack extends Step {
		@Override
		boolean tickBound() {
			return true;
		}

		@Override
		Outcome run(Run run, boolean isTick) {
			GamePort game = run.game;
			boolean stillOurs = run.selectedSlot >= 0 && game.selectedSlot() == run.selectedSlot;
			if (run.settings.get(Options.RETURN_TO_SLOT) && stillOurs && run.previousSlot >= 0
					&& run.previousSlot != run.selectedSlot && game.screen() == Screen.NONE) {
				game.selectSlot(run.previousSlot);
			}
			return Outcome.DONE;
		}

		@Override
		String describe() {
			return "return to held slot";
		}
	}

	/** Opens the player's inventory. */
	static final class OpenInventory extends Step {
		@Override
		boolean tickBound() {
			return true;
		}

		@Override
		Outcome run(Run run, boolean isTick) {
			Screen screen = run.game.screen();
			if (screen == Screen.INVENTORY) {
				return Outcome.DONE;
			}
			if (screen != Screen.NONE) {
				return run.abort("another screen opened");
			}
			run.game.openInventory();
			run.openedInventory = true;
			return Outcome.DONE;
		}

		@Override
		String describe() {
			return "open inventory";
		}
	}

	/**
	 * Moves the cursor onto a slot and rests there.
	 *
	 * The path is planned when the step starts, from wherever the cursor really
	 * is, onto wherever the slot really is. After the rest the step asks the
	 * game which slot it considers hovered. If that is not the target (the
	 * window was resized, the player dragged the mouse away) it plans a short
	 * corrective movement and tries again, a few times, before giving up.
	 */
	static final class PointAt extends Step {
		/** How long to wait for a screen that was just requested to appear. */
		private static final double SCREEN_WAIT_MS = 700;
		private static final double SETTLE_GRACE_MS = 700;
		private static final int MAX_CORRECTIONS = 3;
		/**
		 * Frames to give the game after the cursor arrives before concluding that
		 * it is not on the slot. The game hears of a cursor move a frame or two
		 * late and works out the hovered slot when it next draws.
		 */
		private static final int FRAMES_TO_CATCH_UP = 6;

		private final Selector selector;
		private final double dwellMillis;
		private final boolean optional;
		private final String what;

		private int stage;
		private long began = Long.MIN_VALUE;
		private long moveStarted;
		private long arrived;
		private int framesAtRest;
		private int corrections;
		private CursorDriver driver;

		PointAt(String what, Selector selector, double dwellMillis, boolean optional) {
			this.what = what;
			this.selector = selector;
			this.dwellMillis = dwellMillis;
			this.optional = optional;
		}

		@Override
		Outcome run(Run run, boolean isTick) {
			if (isTick) {
				return Outcome.WAIT;
			}
			GamePort game = run.game;
			if (began == Long.MIN_VALUE) {
				began = game.nanoTime();
			}
			if (!game.windowFocused()) {
				return run.abort("the window lost focus");
			}
			Screen screen = game.screen();
			if (screen != Screen.INVENTORY && screen != Screen.CONTAINER) {
				if (stage == 0 && run.openedInventory && run.millisSince(began) < SCREEN_WAIT_MS) {
					return Outcome.WAIT;
				}
				return run.abort("the inventory closed");
			}

			if (stage == 0) {
				SlotBox box = selector.pick(run, game.slots());
				if (box == null) {
					if (optional) {
						run.target = null;
						return Outcome.DONE;
					}
					return run.abort("nothing to point at (" + what + ")");
				}
				run.target = box;
				begin(run, box);
			}
			run.capture();

			if (stage == 1) {
				Vec2 actual = new Vec2(game.cursorX(), game.cursorY());
				double elapsed = run.millisSince(moveStarted);
				Vec2 put = driver.update(elapsed, actual);
				if (driver.yielded()) {
					run.yielded = true;
					return run.abort("you took the mouse");
				}
				// With the player's mouse shut out the pointer is written every
				// frame, even when the game already has it there: the hand may have
				// dragged the visible pointer somewhere the game never heard about.
				if (put != null && (run.capturing || put.x() != actual.x() || put.y() != actual.y())) {
					game.moveCursor(put.x(), put.y());
					run.lastPut = put;
				}
				if (driver.finished()) {
					stage = 2;
					arrived = game.nanoTime();
					framesAtRest = 0;
				} else if (elapsed > driver.path().duration() + SETTLE_GRACE_MS) {
					return run.abort("the cursor would not settle");
				}
				return Outcome.WAIT;
			}

			// Resting on the slot. A captured pointer is held in place meanwhile.
			framesAtRest++;
			if (run.capturing && run.lastPut != null) {
				game.moveCursor(run.lastPut.x(), run.lastPut.y());
			}
			if (run.millisSince(arrived) < dwellMillis) {
				return Outcome.WAIT;
			}
			if (game.hoveredSlot() == run.target.screenSlot()) {
				return Outcome.DONE;
			}
			if (framesAtRest < FRAMES_TO_CATCH_UP) {
				return Outcome.WAIT;
			}
			if (++corrections > MAX_CORRECTIONS) {
				return run.abort("could not get the cursor onto the slot");
			}
			SlotBox fresh = run.slot(run.target.screenSlot());
			if (fresh == null) {
				return run.abort("the slot disappeared");
			}
			run.target = fresh;
			begin(run, fresh);
			return Outcome.WAIT;
		}

		private void begin(Run run, SlotBox box) {
			GamePort game = run.game;
			Vec2 from = new Vec2(game.cursorX(), game.cursorY());
			MousePath path = MousePlanner.plan(from, box.bounds(), MouseProfile.from(run.settings), run.rng.fork());
			// "Clearly took the mouse" means moving it about a slot and a half's worth.
			double yieldDistance = 1.5 * Math.min(box.bounds().width(), box.bounds().height());
			driver = new CursorDriver(path, run.settings.get(Options.MOUSE_USER), yieldDistance);
			moveStarted = game.nanoTime();
			stage = 1;
		}

		@Override
		String describe() {
			return (stage == 2 ? "rest on " : "move to ") + what;
		}
	}

	/** A key press or click inside the open screen, on the slot the cursor was sent to. */
	static final class Press extends Step {
		enum Kind {
			SWAP_KEY, HOTBAR_KEY, CLICK
		}

		private final Kind kind;
		private final int hotbarSlot;
		private final Item expectSlot;
		private final Item expectCarried;
		private final String expectKey;
		private final boolean recordSource;

		/**
		 * @param expectSlot    what the hovered slot must hold, or null for anything
		 * @param expectCarried what the cursor must be carrying
		 * @param expectKey     when not null, the exact item the hovered slot must hold
		 * @param recordSource  whether the hovered slot is where the off hand's old content will land
		 */
		Press(Kind kind, int hotbarSlot, Item expectSlot, Item expectCarried, String expectKey, boolean recordSource) {
			this.kind = kind;
			this.hotbarSlot = hotbarSlot;
			this.expectSlot = expectSlot;
			this.expectCarried = expectCarried;
			this.expectKey = expectKey;
			this.recordSource = recordSource;
		}

		@Override
		Outcome run(Run run, boolean isTick) {
			if (isTick) {
				return Outcome.WAIT;
			}
			GamePort game = run.game;
			if (run.target == null) {
				// The optional pointing step before this one found nothing to do.
				return Outcome.DONE;
			}
			Screen screen = game.screen();
			if (screen != Screen.INVENTORY && screen != Screen.CONTAINER) {
				return run.abort("the inventory closed");
			}
			if (game.hoveredSlot() != run.target.screenSlot()) {
				return run.abort("the cursor left the slot");
			}
			SlotBox now = run.slot(run.target.screenSlot());
			if (now == null) {
				return run.abort("the slot disappeared");
			}
			if (expectSlot != null && now.item() != expectSlot) {
				return run.abort("the slot no longer holds what was expected");
			}
			if (expectKey != null && !expectKey.equals(game.itemKey(now.inventoryIndex()))) {
				return run.abort("the slot no longer holds the same item");
			}
			if (game.carried() != expectCarried) {
				return run.abort("the cursor is carrying something unexpected");
			}
			run.capture();
			if (recordSource) {
				run.sourceIndex = now.inventoryIndex();
			}
			switch (kind) {
				case SWAP_KEY:
					game.pressSwapKey();
					break;
				case HOTBAR_KEY:
					game.pressHotbarKey(hotbarSlot);
					break;
				case CLICK:
				default:
					game.click();
					break;
			}
			return Outcome.DONE;
		}

		@Override
		String describe() {
			switch (kind) {
				case SWAP_KEY:
					return "press swap-hands";
				case HOTBAR_KEY:
					return "press " + (hotbarSlot + 1);
				default:
					return "click";
			}
		}
	}

	/** Closes the inventory if this plan opened it. */
	static final class Close extends Step {
		@Override
		Outcome run(Run run, boolean isTick) {
			if (isTick) {
				return Outcome.WAIT;
			}
			if (run.openedInventory && run.settings.get(Options.CLOSE_INVENTORY)) {
				Screen screen = run.game.screen();
				if (screen == Screen.INVENTORY || screen == Screen.CONTAINER) {
					run.game.closeScreen();
				}
				run.openedInventory = false;
			}
			// The cursor work is over; whatever follows is keys only.
			run.release();
			return Outcome.DONE;
		}

		@Override
		String describe() {
			return "close inventory";
		}
	}

	/** A container click sent without any screen. */
	static final class Silent extends Step {
		/** Chooses the inventory index to act on when the step runs, or -1 to skip. */
		interface Source {
			int index(Run run);
		}

		private final Source source;
		private final int hotbarSlot;
		private final boolean recordSource;
		private final boolean optional;

		Silent(Source source, int hotbarSlot, boolean recordSource, boolean optional) {
			this.source = source;
			this.hotbarSlot = hotbarSlot;
			this.recordSource = recordSource;
			this.optional = optional;
		}

		@Override
		boolean tickBound() {
			return true;
		}

		@Override
		Outcome run(Run run, boolean isTick) {
			if (run.game.carried() != Item.EMPTY) {
				return run.abort("the cursor is carrying something");
			}
			int index = source.index(run);
			if (index < 0) {
				return optional ? Outcome.DONE : run.abort("nothing to swap");
			}
			if (recordSource) {
				run.sourceIndex = index;
			}
			run.game.silentSwap(index, hotbarSlot);
			return Outcome.DONE;
		}

		@Override
		String describe() {
			return hotbarSlot < 0 ? "silent swap to off hand" : "silent swap to slot " + (hotbarSlot + 1);
		}
	}

	/** Convenience for building step lists. */
	static final class Builder {
		private final List<Step> steps = new ArrayList<>();

		Builder add(Step step) {
			steps.add(step);
			return this;
		}

		Builder pause(double millis) {
			steps.add(new Pause(millis));
			return this;
		}

		boolean isEmpty() {
			return steps.isEmpty();
		}

		Plan build(String name, Run run) {
			return new Plan(name, steps, run);
		}
	}
}
