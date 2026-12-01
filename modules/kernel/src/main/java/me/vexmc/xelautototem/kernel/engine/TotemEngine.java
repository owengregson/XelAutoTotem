package me.vexmc.xelautototem.kernel.engine;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Supplier;

import me.vexmc.xelautototem.kernel.config.Choices.InventoryMethod;
import me.vexmc.xelautototem.kernel.config.Choices.ReplacePolicy;
import me.vexmc.xelautototem.kernel.config.Options;
import me.vexmc.xelautototem.kernel.config.Settings;
import me.vexmc.xelautototem.kernel.engine.Plan.Run;
import me.vexmc.xelautototem.kernel.human.Timing;
import me.vexmc.xelautototem.kernel.port.GamePort;
import me.vexmc.xelautototem.kernel.port.GamePort.Cue;
import me.vexmc.xelautototem.kernel.port.GamePort.Item;
import me.vexmc.xelautototem.kernel.port.GamePort.Screen;
import me.vexmc.xelautototem.kernel.port.GamePort.Threat;
import me.vexmc.xelautototem.kernel.util.Rng;

/**
 * Decides when a totem is wanted and sees the refill through.
 *
 * The engine does not react to events. Every tick it looks at the state of
 * the game and asks one question: given the settings, is there something I
 * should be doing? A pop, a totem thrown away by hand, joining a world with
 * an empty off hand and a refill the server silently undid all look the same
 * to it, and all get fixed the same way. The pop event only sharpens the
 * timing of the reaction and feeds the statistics.
 *
 * <pre>
 *   IDLE --goal appears--> REACTING --delay over--> ACTING --plan done--> CONFIRMING --seen--> IDLE
 *                             ^  |                    |                       |
 *                             |  +--in the way--> WAITING                     |
 *                             +------- retry (a few times) <-----abort/timeout+
 * </pre>
 *
 * Nothing here knows what Minecraft is: the game is a {@link GamePort}.
 */
public final class TotemEngine {
	public enum Phase {
		/** Disabled, not in a world, or in a game mode where totems mean nothing. */
		OFF,
		/** Nothing to do. */
		IDLE,
		/** A goal exists; the reaction delay is running. */
		REACTING,
		/** A goal exists and its delay is over, but something is in the way. */
		WAITING,
		/** A plan is running. */
		ACTING,
		/** The plan is done; waiting for the game to show the result. */
		CONFIRMING,
		/** Retries are used up. Stays here until the situation changes. */
		GAVE_UP
	}

	/** A pop this recent is taken to be what emptied the off hand. */
	private static final long POP_ATTRIBUTION_NANOS = 400_000_000L;
	/** After the player takes the mouse, leave them alone this long. */
	private static final double YIELD_BACKOFF_MS = 1500;
	private static final int TRACE_CAPACITY = 40;

	private final GamePort game;
	private final Supplier<Settings> settingsSource;
	private final Rng rng;
	private final Timing timing;
	private final Planner planner;
	private final EngineStats stats = new EngineStats();
	private final Deque<String> trace = new ArrayDeque<>();

	private Phase phase = Phase.OFF;
	private Goal goal;
	private long goalSince;
	private long actAt;
	private long confirmBy;
	private Plan plan;
	private int attempts;
	private String detail = "";
	private boolean resumeDelayDue;
	private long fingerprintAtGiveUp;

	private long lastPop = Long.MIN_VALUE;
	private boolean popUnanswered;
	private long lastDanger = Long.MIN_VALUE;
	private boolean danger;

	private Displaced displaced;
	private String pendingDisplacedKey;
	/** True while the inventory on screen is one a plan of ours opened and has not closed yet. */
	private boolean ownInventory;
	private int hotbarTotemsBefore;

	private int totems;
	private int hotbarTotems;

	public TotemEngine(GamePort game, Supplier<Settings> settings, Rng rng) {
		this.game = game;
		this.settingsSource = settings;
		this.rng = rng;
		this.timing = new Timing(rng.fork());
		this.planner = new Planner(game, timing, rng.fork());
	}

	// ---- entry points ----------------------------------------------------------

	/** Call once per client tick. */
	public void onTick() {
		Settings s = settingsSource.get();
		if (!s.get(Options.ENABLED) || !game.inWorld() || !game.survivalLike()) {
			switchOff(s);
			return;
		}
		if (game.paused()) {
			return;
		}
		if (phase == Phase.OFF) {
			phase = Phase.IDLE;
			detail = "";
		}
		long now = game.nanoTime();
		observe(s, now);

		if (phase == Phase.ACTING) {
			if (goal != Goal.TOTEM && decide(s, now) == Goal.TOTEM) {
				// Something more urgent came up in the middle of housekeeping. Drop
				// it where it stands; the inventory, if open, is reused.
				note("interrupted by a totem need");
				ownInventory = plan.context().openedInventory;
				plan.context().release();
				plan = null;
				begin(Goal.TOTEM, s, now);
				if (now >= actAt) {
					start(s, now);
				}
				return;
			}
			advance(true);
			return;
		}
		if (phase == Phase.CONFIRMING) {
			if (goal != Goal.TOTEM && decide(s, now) == Goal.TOTEM) {
				note("interrupted by a totem need");
				plan = null;
				begin(Goal.TOTEM, s, now);
				if (now >= actAt) {
					start(s, now);
				}
				return;
			}
			confirm(s, now);
			return;
		}

		Goal wanted = decide(s, now);
		if (wanted == null) {
			if (goal != null) {
				note("no longer needed: " + goal.label());
			}
			goal = null;
			attempts = 0;
			phase = Phase.IDLE;
			detail = "";
			return;
		}
		if (wanted != goal) {
			begin(wanted, s, now);
		}
		if (phase == Phase.GAVE_UP) {
			if (fingerprint() == fingerprintAtGiveUp) {
				return;
			}
			// Something moved in the inventory: worth another go.
			attempts = 0;
			phase = Phase.REACTING;
			actAt = now;
		}
		if (now >= actAt) {
			start(s, now);
		}
	}

	/** Call once per rendered frame. Cursor movement and input inside screens happen here. */
	public void onFrame() {
		if (phase == Phase.ACTING && !game.paused()) {
			advance(false);
		}
	}

	/** Call when the local player's totem pops. */
	public void onPop() {
		lastPop = game.nanoTime();
		popUnanswered = true;
		stats.pops++;
		note("pop");
	}

	// ---- observation -------------------------------------------------------------

	private void observe(Settings s, long now) {
		int total = game.itemAt(GamePort.OFFHAND) == Item.TOTEM ? 1 : 0;
		int onHotbar = 0;
		for (int i = 0; i < GamePort.STORAGE_SIZE; i++) {
			if (game.itemAt(i) == Item.TOTEM) {
				total++;
				if (i < GamePort.HOTBAR_SIZE) {
					onHotbar++;
				}
			}
		}
		if (game.carried() == Item.TOTEM) {
			total++;
		}
		hotbarTotems = onHotbar;
		alert(s, total);
		totems = total;
		if (game.screen() == Screen.NONE) {
			ownInventory = false;
		}

		danger = inDanger(s);
		if (danger) {
			lastDanger = now;
		}
	}

	/** Plays a warning when the number of totems has just dropped to the warning level or to zero. */
	private void alert(Settings s, int total) {
		if (total >= totems || !s.get(Options.ALERT_SOUND)) {
			return;
		}
		int warnAt = s.get(Options.HUD_LOW);
		if (total == 0) {
			game.play(Cue.OUT);
		} else if (warnAt > 0 && total <= warnAt) {
			game.play(Cue.LOW);
		}
	}

	private boolean inDanger(Settings s) {
		int health = s.get(Options.DANGER_HEALTH);
		if (health > 0 && game.effectiveHealth() <= health) {
			return true;
		}
		int fall = s.get(Options.DANGER_FALL);
		if (fall > 0 && game.fallDistance() > fall) {
			return true;
		}
		if (s.get(Options.DANGER_GLIDING) && game.gliding()) {
			return true;
		}
		int crystals = s.get(Options.DANGER_CRYSTALS);
		if (crystals > 0 && game.nearestThreat(Threat.END_CRYSTAL, crystals) <= crystals) {
			return true;
		}
		int explosives = s.get(Options.DANGER_EXPLOSIVES);
		return explosives > 0 && game.nearestThreat(Threat.EXPLOSIVE, explosives) <= explosives;
	}

	// ---- deciding ------------------------------------------------------------------

	private Goal decide(Settings s, long now) {
		Item off = game.itemAt(GamePort.OFFHAND);
		ReplacePolicy replace = s.get(Options.REPLACE);
		boolean dangerMatters = replace == ReplacePolicy.IN_DANGER;

		if (off != Item.TOTEM && haveUsableTotem(s)) {
			boolean refill = off == Item.EMPTY && s.get(Options.REFILL_EMPTY);
			boolean force = replace == ReplacePolicy.ALWAYS || (dangerMatters && danger);
			if (refill || force) {
				return Goal.TOTEM;
			}
		}

		if (displaced != null) {
			boolean stillThere = displaced.key().equals(game.itemKey(displaced.index()));
			if (!stillThere || off == Item.OTHER) {
				// The player moved things around. It is theirs to manage now.
				displaced = null;
			} else if (dangerMatters && s.get(Options.RESTORE_ITEM) && !danger
					&& millisBetween(lastDanger, now) >= s.get(Options.RESTORE_CALM) * 1000.0) {
				// With a totem in the off hand this trades it back. With the off hand
				// empty and no totems left, the old item is better than nothing.
				return Goal.RESTORE;
			}
		}

		if (s.get(Options.RESTOCK) && s.get(Options.INVENTORY_METHOD) != InventoryMethod.NONE
				&& planner.restockDeficit(s) > 0 && !planner.restockSlots(s).isEmpty()
				&& millisBetween(lastPop, now) >= s.get(Options.RESTOCK_CALM) * 1000.0) {
			return Goal.RESTOCK;
		}
		return null;
	}

	/** Whether a totem exists somewhere the configured techniques are allowed to take it from. */
	private boolean haveUsableTotem(Settings s) {
		if (game.carried() == Item.TOTEM) {
			return true;
		}
		boolean rowsAllowed = s.get(Options.INVENTORY_METHOD) != InventoryMethod.NONE;
		for (int i = 0; i < GamePort.STORAGE_SIZE; i++) {
			if (game.itemAt(i) == Item.TOTEM && (i < GamePort.HOTBAR_SIZE || rowsAllowed)) {
				return true;
			}
		}
		return false;
	}

	private void begin(Goal wanted, Settings s, long now) {
		goal = wanted;
		attempts = 0;
		resumeDelayDue = false;
		timing.beginRefill();
		// If a pop just happened, the clock started then, not on the tick the
		// emptied off hand reached us.
		boolean fromPop = wanted == Goal.TOTEM && popUnanswered && now - lastPop <= POP_ATTRIBUTION_NANOS;
		goalSince = fromPop ? lastPop : now;
		popUnanswered = false;
		double delay = timing.reaction(s);
		actAt = goalSince + (long) (delay * 1_000_000);
		phase = Phase.REACTING;
		detail = "reacting";
		note("goal: " + wanted.label() + ", reaction " + Math.round(delay) + " ms");
	}

	// ---- acting ----------------------------------------------------------------------

	private void start(Settings s, long now) {
		Planner.Result result = planner.plan(goal, s, displaced, ownInventory);
		if (result.plan == null) {
			if (result.waitingFor != null) {
				if (phase != Phase.WAITING) {
					note("waiting: " + result.waitingFor);
				}
				phase = Phase.WAITING;
				detail = result.waitingFor;
				resumeDelayDue = true;
			} else {
				if (phase != Phase.GAVE_UP) {
					note("cannot: " + result.impossible);
				}
				giveUp(result.impossible);
			}
			return;
		}
		if (resumeDelayDue) {
			// Whatever was in the way has just gone. A person needs a moment to
			// notice that too.
			resumeDelayDue = false;
			actAt = now + (long) (timing.sample(s, Options.KEY_GAP) * 1_000_000);
			phase = Phase.REACTING;
			detail = "reacting";
			if (actAt > now) {
				return;
			}
		}
		plan = result.plan;
		pendingDisplacedKey = goal == Goal.TOTEM && game.itemAt(GamePort.OFFHAND) == Item.OTHER
				? game.itemKey(GamePort.OFFHAND)
				: null;
		hotbarTotemsBefore = hotbarTotems;
		phase = Phase.ACTING;
		detail = plan.name();
		note("plan: " + plan.name() + " (" + plan.stepCount() + " steps, attempt " + (attempts + 1) + ")");
		advance(true);
	}

	private void advance(boolean isTick) {
		Plan.State state = plan.run(isTick);
		if (state == Plan.State.RUNNING) {
			detail = plan.currentStep();
			return;
		}
		Settings s = plan.context().settings;
		long now = game.nanoTime();
		// However the plan ended, the player gets their mouse back first.
		plan.context().release();
		ownInventory = plan.context().openedInventory && game.screen() == Screen.INVENTORY;
		if (state == Plan.State.FINISHED) {
			phase = Phase.CONFIRMING;
			detail = "confirming";
			confirmBy = now + s.get(Options.CONFIRM_TIMEOUT) * 1_000_000L;
			confirm(s, now);
			return;
		}
		// Aborted.
		Run run = plan.context();
		note("aborted: " + run.abortReason);
		tidyUp(run);
		plan = null;
		if (run.yielded) {
			phase = Phase.REACTING;
			detail = "yielded to you";
			actAt = now + (long) (YIELD_BACKOFF_MS * 1_000_000);
			return;
		}
		retryOrGiveUp(s, now, run.abortReason);
	}

	/** Leaves the game the way a person who changed their mind would. */
	private void tidyUp(Run run) {
		if (run.yielded) {
			return;
		}
		if (run.openedInventory && run.settings.get(Options.CLOSE_INVENTORY)) {
			Screen screen = game.screen();
			if ((screen == Screen.INVENTORY || screen == Screen.CONTAINER) && game.carried() == Item.EMPTY) {
				game.closeScreen();
			}
		}
		if (run.selectedSlot >= 0 && run.previousSlot >= 0 && game.screen() == Screen.NONE
				&& game.selectedSlot() == run.selectedSlot && run.settings.get(Options.RETURN_TO_SLOT)) {
			game.selectSlot(run.previousSlot);
		}
	}

	private void confirm(Settings s, long now) {
		if (achieved()) {
			succeed(now);
			return;
		}
		if (now >= confirmBy) {
			note("not confirmed in time");
			plan = null;
			retryOrGiveUp(s, now, "the server did not confirm");
		}
	}

	private boolean achieved() {
		switch (goal) {
			case TOTEM:
				return game.itemAt(GamePort.OFFHAND) == Item.TOTEM;
			case RESTORE:
				return displaced == null || displaced.key().equals(game.itemKey(GamePort.OFFHAND));
			case RESTOCK:
			default:
				return hotbarTotems > hotbarTotemsBefore;
		}
	}

	private void succeed(long now) {
		double took = millisBetween(goalSince, now);
		if (goal == Goal.TOTEM) {
			stats.recordRefill(took);
			if (pendingDisplacedKey != null && plan != null) {
				int index = plan.context().sourceIndex;
				if (index >= 0 && pendingDisplacedKey.equals(game.itemKey(index))) {
					displaced = new Displaced(pendingDisplacedKey, index);
				}
			}
		} else if (goal == Goal.RESTORE) {
			displaced = null;
		}
		note("done: " + goal.label() + " in " + Math.round(took) + " ms");
		pendingDisplacedKey = null;
		plan = null;
		goal = null;
		attempts = 0;
		phase = Phase.IDLE;
		detail = "";
	}

	private void retryOrGiveUp(Settings s, long now, String reason) {
		attempts++;
		if (attempts > s.get(Options.RETRIES)) {
			giveUp(reason);
			return;
		}
		// A retry is a second look, not a fresh surprise: a short pause, not a full reaction.
		double pause = timing.sample(s, Options.KEY_GAP) * 2;
		actAt = now + (long) (pause * 1_000_000);
		phase = Phase.REACTING;
		detail = "retrying";
	}

	private void giveUp(String reason) {
		phase = Phase.GAVE_UP;
		detail = reason == null ? "gave up" : reason;
		fingerprintAtGiveUp = fingerprint();
		plan = null;
	}

	private void switchOff(Settings s) {
		if (plan != null) {
			plan.context().release();
		}
		if (phase == Phase.ACTING && plan != null && game.inWorld()) {
			tidyUp(plan.context());
		}
		plan = null;
		goal = null;
		attempts = 0;
		displaced = null;
		popUnanswered = false;
		ownInventory = false;
		phase = Phase.OFF;
		detail = !s.get(Options.ENABLED) ? "disabled" : "";
		if (!game.inWorld()) {
			totems = 0;
			hotbarTotems = 0;
		}
	}

	/** Changes whenever anything relevant in the inventory or on screen changes. */
	private long fingerprint() {
		long hash = 1125899906842597L;
		for (int i = 0; i < GamePort.STORAGE_SIZE; i++) {
			hash = 31 * hash + game.itemAt(i).ordinal();
		}
		hash = 31 * hash + game.itemAt(GamePort.OFFHAND).ordinal();
		hash = 31 * hash + game.screen().ordinal();
		hash = 31 * hash + (game.windowFocused() ? 1 : 0);
		hash = 31 * hash + stats.pops;
		return hash;
	}

	private static double millisBetween(long earlier, long later) {
		if (earlier == Long.MIN_VALUE) {
			return Double.POSITIVE_INFINITY;
		}
		return (later - earlier) / 1_000_000.0;
	}

	private void note(String line) {
		if (trace.size() == TRACE_CAPACITY) {
			trace.removeFirst();
		}
		trace.addLast(line);
	}

	// ---- for the HUD, the debug overlay and tests --------------------------------------

	public Phase phase() {
		return phase;
	}

	/** The goal being worked on, or null. */
	public Goal goal() {
		return goal;
	}

	/** A few words on what is happening right now. */
	public String detail() {
		return detail;
	}

	/** Totems carried in total, including the off hand. */
	public int totems() {
		return totems;
	}

	public int hotbarTotems() {
		return hotbarTotems;
	}

	public boolean danger() {
		return danger;
	}

	public EngineStats stats() {
		return stats;
	}

	/** The most recent engine events, oldest first. */
	public List<String> trace() {
		return new ArrayList<>(trace);
	}
}
