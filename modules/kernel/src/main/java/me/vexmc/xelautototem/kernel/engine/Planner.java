package me.vexmc.xelautototem.kernel.engine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import me.vexmc.xelautototem.kernel.config.Choices.BusyPolicy;
import me.vexmc.xelautototem.kernel.config.Choices.InventoryMethod;
import me.vexmc.xelautototem.kernel.config.Choices.SlotChoice;
import me.vexmc.xelautototem.kernel.config.Options;
import me.vexmc.xelautototem.kernel.config.Settings;
import me.vexmc.xelautototem.kernel.engine.Plan.Builder;
import me.vexmc.xelautototem.kernel.engine.Plan.Close;
import me.vexmc.xelautototem.kernel.engine.Plan.OpenInventory;
import me.vexmc.xelautototem.kernel.engine.Plan.PointAt;
import me.vexmc.xelautototem.kernel.engine.Plan.Press;
import me.vexmc.xelautototem.kernel.engine.Plan.Run;
import me.vexmc.xelautototem.kernel.engine.Plan.Select;
import me.vexmc.xelautototem.kernel.engine.Plan.SelectBack;
import me.vexmc.xelautototem.kernel.engine.Plan.Selector;
import me.vexmc.xelautototem.kernel.engine.Plan.Silent;
import me.vexmc.xelautototem.kernel.engine.Plan.SwapHands;
import me.vexmc.xelautototem.kernel.human.Timing;
import me.vexmc.xelautototem.kernel.port.GamePort;
import me.vexmc.xelautototem.kernel.port.GamePort.Item;
import me.vexmc.xelautototem.kernel.port.GamePort.Screen;
import me.vexmc.xelautototem.kernel.port.SlotBox;
import me.vexmc.xelautototem.kernel.util.Rng;
import me.vexmc.xelautototem.kernel.util.Vec2;

/**
 * Turns a goal into a {@link Plan}, given the state of the game and the
 * player's settings.
 *
 * The answer is one of three things: a plan, a reason the goal has to wait
 * (a screen is in the way, the window is in the background), or the finding
 * that it cannot be done at all with what the player allows.
 *
 * <h2>Techniques</h2>
 *
 * <ul>
 * <li><b>Hotbar</b>: hold the totem's hotbar slot, press swap-hands, go back.
 * No screen involved.</li>
 * <li><b>Hover + swap key</b>: with the inventory open, put the cursor on a
 * totem and press swap-hands.</li>
 * <li><b>Click and place</b>: pick the totem up, drop it on the off-hand
 * slot, and put down whatever came out of the off hand.</li>
 * <li><b>Through the hotbar</b>: number-key the totem onto the hotbar in the
 * inventory, close it, then do the hotbar technique.</li>
 * <li><b>Silent</b>: send the container click without any screen.</li>
 * </ul>
 */
final class Planner {
	/** Most hotbar slots filled during one visit to the inventory. */
	private static final int MAX_RESTOCKS_PER_VISIT = 2;

	private final GamePort game;
	private final Timing timing;
	private final Rng rng;

	Planner(GamePort game, Timing timing, Rng rng) {
		this.game = game;
		this.timing = timing;
		this.rng = rng;
	}

	/** Outcome of planning. Exactly one of {@link #plan} and {@link #waitingFor} is set, or neither when impossible. */
	static final class Result {
		final Plan plan;
		final String waitingFor;
		final String impossible;

		private Result(Plan plan, String waitingFor, String impossible) {
			this.plan = plan;
			this.waitingFor = waitingFor;
			this.impossible = impossible;
		}

		static Result of(Plan plan) {
			return new Result(plan, null, null);
		}

		static Result waiting(String reason) {
			return new Result(null, reason, null);
		}

		static Result impossible(String reason) {
			return new Result(null, null, reason);
		}
	}

	/**
	 * @param goal      what to achieve
	 * @param settings  the snapshot this plan will use throughout
	 * @param displaced the item to put back, for {@link Goal#RESTORE}
	 * @param ownScreen true when the inventory on screen is one an earlier plan opened and left open
	 */
	Result plan(Goal goal, Settings settings, Displaced displaced, boolean ownScreen) {
		if (!game.windowFocused() && !settings.get(Options.WHILE_UNFOCUSED)) {
			return Result.waiting("window in background");
		}
		Result result = ownScreen ? continueInOwnInventory(goal, settings, displaced) : null;
		if (result != null) {
			applyBudget(result.plan, settings);
			return result;
		}
		switch (goal) {
			case TOTEM:
				result = planTotem(settings);
				break;
			case RESTORE:
				result = planRestore(settings, displaced);
				break;
			case RESTOCK:
			default:
				result = planRestock(settings);
				break;
		}
		if (result.plan != null) {
			applyBudget(result.plan, settings);
		}
		return result;
	}

	/**
	 * The inventory is open because the mod opened it a moment ago for something
	 * else. Carry on in it and close it afterwards, instead of closing and
	 * reopening. Returns null when that is not possible, and normal planning
	 * takes over.
	 */
	private Result continueInOwnInventory(Goal goal, Settings s, Displaced displaced) {
		InventoryMethod method = s.get(Options.INVENTORY_METHOD);
		if (game.screen() != Screen.INVENTORY || !method.usesCursor() || !game.windowFocused()
				|| game.carried() != Item.EMPTY) {
			return null;
		}
		Run run = new Run(game, s, rng);
		run.openedInventory = true;
		Builder b = new Builder();
		switch (goal) {
			case TOTEM:
				inScreenSwap(s, b, method == InventoryMethod.PICK_AND_PLACE);
				restockWhileOpen(s, b, 1);
				break;
			case RESTORE:
				int index = displaced.index();
				b.add(new PointAt("the stored item", (r, slots) -> byInventoryIndex(slots, index), dwell(s), false));
				b.add(new Press(Press.Kind.SWAP_KEY, -1, Item.OTHER, Item.EMPTY, displaced.key(), false));
				break;
			case RESTOCK:
			default:
				restockWhileOpen(s, b, 0);
				break;
		}
		b.pause(sample(s, Options.CLOSE));
		b.add(new Close());
		return Result.of(b.build("continue in open inventory", run));
	}

	// ---- putting a totem in the off hand ---------------------------------------

	private Result planTotem(Settings s) {
		Screen screen = game.screen();
		InventoryMethod method = s.get(Options.INVENTORY_METHOD);
		BusyPolicy busy = s.get(Options.WHEN_BUSY);
		boolean focused = game.windowFocused();
		Run run = new Run(game, s, rng);

		if (screen == Screen.NONE) {
			int hotbarTotem = hotbarTotem();
			boolean anyInRows = firstInRows(Item.TOTEM) >= 0;
			if (hotbarTotem >= 0 && (s.get(Options.HOTBAR_FIRST) || method == InventoryMethod.NONE || !anyInRows
					&& method == InventoryMethod.VIA_HOTBAR)) {
				return Result.of(hotbarSwap(s, run, hotbarTotem, Item.TOTEM, null, "hotbar swap"));
			}
			if (method == InventoryMethod.NONE) {
				return Result.impossible("no totem on the hotbar");
			}
			if (method == InventoryMethod.SILENT || !focused) {
				return Result.of(silentTotem(s, run));
			}
			return Result.of(openAndSwap(s, run, method));
		}

		if (busy == BusyPolicy.SILENT) {
			return method == InventoryMethod.NONE && !s.get(Options.HOTBAR_FIRST)
					? Result.impossible("inventory totems are disabled")
					: Result.of(silentTotem(s, run));
		}
		if (busy == BusyPolicy.WAIT || screen == Screen.OTHER) {
			return Result.waiting("a screen is open");
		}

		// TAKE_OVER inside a screen that shows the inventory.
		if (method == InventoryMethod.SILENT || !focused) {
			return Result.of(silentTotem(s, run));
		}
		Item carried = game.carried();
		if (carried == Item.OTHER) {
			return Result.waiting("an item is on the cursor");
		}
		Builder b = new Builder();
		if (carried == Item.TOTEM) {
			if (screen != Screen.INVENTORY) {
				return Result.waiting("a totem is on the cursor");
			}
			// The player is already holding one: just finish the job for them.
			b.add(new PointAt("off-hand slot", Planner::offhandSlot, dwell(s), false));
			b.add(new Press(Press.Kind.CLICK, -1, null, Item.TOTEM, null, false));
			return Result.of(b.build("place carried totem", run));
		}
		boolean clickAndPlace = method == InventoryMethod.PICK_AND_PLACE && screen == Screen.INVENTORY;
		inScreenSwap(s, b, clickAndPlace);
		return Result.of(b.build(clickAndPlace ? "click and place" : "hover swap", run));
	}

	/** Hold a hotbar slot, swap hands, go back. */
	private Plan hotbarSwap(Settings s, Run run, int slot, Item expected, String expectedKey, String name) {
		Builder b = new Builder();
		hotbarSwapSteps(s, b, slot, expected, expectedKey);
		return b.build(name, run);
	}

	private void hotbarSwapSteps(Settings s, Builder b, int slot, Item expected, String expectedKey) {
		boolean alreadyHeld = game.selectedSlot() == slot && game.screen() == Screen.NONE;
		b.add(new Select(slot));
		if (!alreadyHeld) {
			b.pause(gap(s));
		}
		b.add(new SwapHands(expected, expectedKey));
		if (!alreadyHeld) {
			b.pause(gap(s));
			b.add(new SelectBack());
		}
	}

	private Plan openAndSwap(Settings s, Run run, InventoryMethod method) {
		Builder b = new Builder();
		if (method == InventoryMethod.VIA_HOTBAR) {
			int slot = restockSlot(s, true);
			if (slot >= 0 && firstInRows(Item.TOTEM) >= 0) {
				b.add(new OpenInventory());
				b.pause(sample(s, Options.INVENTORY_OPEN));
				b.add(new PointAt("a totem", totemSelector(s, Scope.ROWS_ONLY), dwell(s), false));
				b.add(new Press(Press.Kind.HOTBAR_KEY, slot, Item.TOTEM, Item.EMPTY, null, false));
				b.pause(sample(s, Options.CLOSE));
				b.add(new Close());
				b.pause(gap(s));
				// The totem is not on the hotbar yet when this plan is built, so the
				// swap step checks for it when it runs.
				b.add(new Select(slot));
				b.pause(gap(s));
				b.add(new SwapHands(Item.TOTEM, null));
				b.pause(gap(s));
				b.add(new SelectBack());
				return b.build("through the hotbar", run);
			}
			// No free hotbar slot to pass it through: fall back to a direct swap.
		}
		b.add(new OpenInventory());
		b.pause(sample(s, Options.INVENTORY_OPEN));
		boolean clickAndPlace = method == InventoryMethod.PICK_AND_PLACE;
		inScreenSwap(s, b, clickAndPlace);
		restockWhileOpen(s, b, 1);
		b.pause(sample(s, Options.CLOSE));
		b.add(new Close());
		return b.build(clickAndPlace ? "click and place" : "hover swap", run);
	}

	/** The steps that move a totem to the off hand inside an already open inventory. */
	private void inScreenSwap(Settings s, Builder b, boolean clickAndPlace) {
		// With restocking on, hotbar totems are worth more where they are: take one
		// from the rows when there is one.
		Scope scope = s.get(Options.RESTOCK) ? Scope.ROWS_PREFERRED : Scope.ANY;
		if (!clickAndPlace) {
			b.add(new PointAt("a totem", totemSelector(s, scope), dwell(s), false));
			b.add(new Press(Press.Kind.SWAP_KEY, -1, Item.TOTEM, Item.EMPTY, null, true));
			return;
		}
		boolean offhandOccupied = game.itemAt(GamePort.OFFHAND) != Item.EMPTY;
		b.add(new PointAt("a totem", totemSelector(s, scope), dwell(s), false));
		b.add(new Press(Press.Kind.CLICK, -1, Item.TOTEM, Item.EMPTY, null, true));
		b.add(new PointAt("off-hand slot", Planner::offhandSlot, dwell(s), false));
		b.add(new Press(Press.Kind.CLICK, -1, null, Item.TOTEM, null, false));
		if (offhandOccupied) {
			// What was in the off hand is now on the cursor. Put it where the totem came from.
			b.add(new PointAt("the emptied slot", (run, slots) -> byInventoryIndex(slots, run.sourceIndex), dwell(s), false));
			b.add(new Press(Press.Kind.CLICK, -1, Item.EMPTY, Item.OTHER, null, false));
		}
	}

	private Plan silentTotem(Settings s, Run run) {
		Builder b = new Builder();
		b.add(new Silent(r -> anyTotemIndex(s), -1, true, false));
		if (s.get(Options.RESTOCK)) {
			silentRestockSteps(s, b, 1);
		}
		return b.build("silent swap", run);
	}

	// ---- putting the displaced item back ----------------------------------------

	private Result planRestore(Settings s, Displaced displaced) {
		Screen screen = game.screen();
		InventoryMethod method = s.get(Options.INVENTORY_METHOD);
		Run run = new Run(game, s, rng);
		int index = displaced.index();

		if (screen != Screen.NONE) {
			// Not urgent, so never fight the player for a screen they opened.
			return s.get(Options.WHEN_BUSY) == BusyPolicy.SILENT
					? Result.of(silentIndex(run, index))
					: Result.waiting("a screen is open");
		}
		if (index < GamePort.HOTBAR_SIZE && (s.get(Options.HOTBAR_FIRST) || !method.usesCursor())
				&& method != InventoryMethod.SILENT) {
			return Result.of(hotbarSwap(s, run, index, Item.OTHER, displaced.key(), "restore from hotbar"));
		}
		if (method == InventoryMethod.NONE) {
			return Result.impossible("inventory items are left alone");
		}
		if (method == InventoryMethod.SILENT || !game.windowFocused()) {
			return Result.of(silentIndex(run, index));
		}
		Builder b = new Builder();
		b.add(new OpenInventory());
		b.pause(sample(s, Options.INVENTORY_OPEN));
		b.add(new PointAt("the stored item", (r, slots) -> byInventoryIndex(slots, index), dwell(s), false));
		b.add(new Press(Press.Kind.SWAP_KEY, -1, Item.OTHER, Item.EMPTY, displaced.key(), false));
		b.pause(sample(s, Options.CLOSE));
		b.add(new Close());
		return Result.of(b.build("restore item", run));
	}

	private Plan silentIndex(Run run, int index) {
		Builder b = new Builder();
		b.add(new Silent(r -> index, -1, false, false));
		return b.build("silent restore", run);
	}

	// ---- keeping totems on the hotbar -------------------------------------------

	private Result planRestock(Settings s) {
		Screen screen = game.screen();
		InventoryMethod method = s.get(Options.INVENTORY_METHOD);
		Run run = new Run(game, s, rng);
		int wanted = restockDeficit(s);
		if (wanted <= 0 || method == InventoryMethod.NONE) {
			return Result.impossible("nothing to restock");
		}
		if (screen != Screen.NONE) {
			if (s.get(Options.WHEN_BUSY) != BusyPolicy.SILENT) {
				return Result.waiting("a screen is open");
			}
			Builder b = new Builder();
			silentRestockSteps(s, b, wanted);
			return Result.of(b.build("silent restock", run));
		}
		Builder b = new Builder();
		if (method == InventoryMethod.SILENT || !game.windowFocused()) {
			silentRestockSteps(s, b, wanted);
			return Result.of(b.build("silent restock", run));
		}
		b.add(new OpenInventory());
		b.pause(sample(s, Options.INVENTORY_OPEN));
		restockWhileOpen(s, b, 0);
		b.pause(sample(s, Options.CLOSE));
		b.add(new Close());
		return Result.of(b.build("restock hotbar", run));
	}

	/**
	 * Adds the steps that number-key spare totems onto the hotbar while the
	 * inventory is open anyway.
	 *
	 * @param reserved totems in the main rows that an earlier step of the same plan will have taken
	 */
	private void restockWhileOpen(Settings s, Builder b, int reserved) {
		if (!s.get(Options.RESTOCK)) {
			return;
		}
		List<Integer> targets = restockSlots(s);
		int spare = countRows(Item.TOTEM) - reserved;
		int moves = Math.min(Math.min(targets.size(), restockDeficit(s)), Math.min(spare, MAX_RESTOCKS_PER_VISIT));
		for (int i = 0; i < moves; i++) {
			int slot = targets.get(i);
			// Optional: if the earlier swap happened to use the last spare totem,
			// these two steps quietly do nothing.
			b.add(new PointAt("a spare totem", totemSelector(s, Scope.ROWS_ONLY), dwell(s), true));
			b.add(new Press(Press.Kind.HOTBAR_KEY, slot, Item.TOTEM, Item.EMPTY, null, false));
		}
	}

	private void silentRestockSteps(Settings s, Builder b, int most) {
		List<Integer> targets = restockSlots(s);
		int moves = Math.min(Math.min(targets.size(), restockDeficit(s)), most);
		for (int i = 0; i < moves; i++) {
			b.add(new Silent(r -> firstInRows(Item.TOTEM), targets.get(i), false, true));
		}
	}

	// ---- reading the inventory ----------------------------------------------------

	/** How many more hotbar totems the player wants than they have. */
	int restockDeficit(Settings s) {
		if (!s.get(Options.RESTOCK) || countRows(Item.TOTEM) == 0) {
			return 0;
		}
		int have = 0;
		for (int i = 0; i < GamePort.HOTBAR_SIZE; i++) {
			if (game.itemAt(i) == Item.TOTEM) {
				have++;
			}
		}
		return Math.max(0, s.get(Options.RESTOCK_COUNT) - have);
	}

	/** Hotbar slots a totem may be put in right now, in filling order. */
	List<Integer> restockSlots(Settings s) {
		int mask = s.get(Options.RESTOCK_SLOTS);
		List<Integer> empty = new ArrayList<>();
		List<Integer> occupied = new ArrayList<>();
		for (int i = 0; i < GamePort.HOTBAR_SIZE; i++) {
			if ((mask & (1 << i)) == 0) {
				continue;
			}
			Item item = game.itemAt(i);
			if (item == Item.EMPTY) {
				empty.add(i);
			} else if (item == Item.OTHER && s.get(Options.RESTOCK_DISPLACE)) {
				occupied.add(i);
			}
		}
		empty.addAll(occupied);
		return empty;
	}

	/** A hotbar slot to pass a totem through, or -1. */
	private int restockSlot(Settings s, boolean emptyOnly) {
		for (int slot : restockSlots(s)) {
			if (!emptyOnly || game.itemAt(slot) == Item.EMPTY) {
				return slot;
			}
		}
		// Passing through ignores the allowed-slots setting when nothing allowed is free.
		for (int i = 0; i < GamePort.HOTBAR_SIZE; i++) {
			if (game.itemAt(i) == Item.EMPTY) {
				return i;
			}
		}
		return -1;
	}

	/** The hotbar totem that takes the least effort to reach from the held slot, or -1. */
	private int hotbarTotem() {
		int held = game.selectedSlot();
		int best = -1;
		int bestDistance = Integer.MAX_VALUE;
		for (int i = 0; i < GamePort.HOTBAR_SIZE; i++) {
			if (game.itemAt(i) != Item.TOTEM) {
				continue;
			}
			int distance = Math.abs(i - held);
			if (distance < bestDistance || (distance == bestDistance && rng.chance(0.5))) {
				best = i;
				bestDistance = distance;
			}
		}
		return best;
	}

	private int firstInRows(Item item) {
		for (int i = GamePort.HOTBAR_SIZE; i < GamePort.STORAGE_SIZE; i++) {
			if (game.itemAt(i) == item) {
				return i;
			}
		}
		return -1;
	}

	private int countRows(Item item) {
		int count = 0;
		for (int i = GamePort.HOTBAR_SIZE; i < GamePort.STORAGE_SIZE; i++) {
			if (game.itemAt(i) == item) {
				count++;
			}
		}
		return count;
	}

	/** Any totem for a silent swap: the rows first, so hotbar totems stay where they are quick to reach. */
	private int anyTotemIndex(Settings s) {
		int inRows = firstInRows(Item.TOTEM);
		if (inRows >= 0 && s.get(Options.INVENTORY_METHOD) != InventoryMethod.NONE) {
			return inRows;
		}
		for (int i = 0; i < GamePort.HOTBAR_SIZE; i++) {
			if (game.itemAt(i) == Item.TOTEM) {
				return i;
			}
		}
		return inRows;
	}

	// ---- choosing a slot on screen --------------------------------------------------

	private static SlotBox offhandSlot(Run run, List<SlotBox> slots) {
		for (SlotBox box : slots) {
			if (box.isOffhand()) {
				return box;
			}
		}
		return null;
	}

	private static SlotBox byInventoryIndex(List<SlotBox> slots, int index) {
		for (SlotBox box : slots) {
			if (box.inventoryIndex() == index) {
				return box;
			}
		}
		return null;
	}

	/** Which of the totems on screen a pointing step may choose from. */
	private enum Scope {
		ANY,
		/** Never a hotbar totem: those are already where restocking wants them. */
		ROWS_ONLY,
		/** A totem from the rows if there is one, otherwise any. */
		ROWS_PREFERRED
	}

	/** Picks one of the totems on screen the way the player's setting says. */
	private Selector totemSelector(Settings s, Scope scope) {
		SlotChoice choice = s.get(Options.SLOT_CHOICE);
		return (run, slots) -> {
			List<SlotBox> candidates = new ArrayList<>();
			List<SlotBox> onHotbar = new ArrayList<>();
			for (SlotBox box : slots) {
				if (box.isPlayerStorage() && box.item() == Item.TOTEM) {
					(box.isHotbar() && scope != Scope.ANY ? onHotbar : candidates).add(box);
				}
			}
			if (candidates.isEmpty() && scope == Scope.ROWS_PREFERRED) {
				candidates = onHotbar;
			}
			if (candidates.isEmpty()) {
				return null;
			}
			Vec2 cursor = new Vec2(run.game.cursorX(), run.game.cursorY());
			Comparator<SlotBox> reading = Comparator
					.comparingDouble((SlotBox box) -> box.bounds().y())
					.thenComparingDouble(box -> box.bounds().x());
			Comparator<SlotBox> nearness = Comparator.comparingDouble(box -> box.bounds().center().distanceTo(cursor));
			switch (choice) {
				case FIRST:
					return candidates.stream().min(reading).get();
				case LAST:
					return candidates.stream().max(reading).get();
				case RANDOM:
					return candidates.get(run.rng.intBetween(0, candidates.size() - 1));
				case NEAREST:
					return candidates.stream().min(nearness).get();
				case NEAR:
				default:
					return weightedByNearness(candidates, cursor, run.rng);
			}
		};
	}

	/**
	 * Mostly the nearest slot, sometimes a neighbour. The weight of a slot
	 * halves for roughly every slot-width it is farther away than the nearest.
	 */
	private static SlotBox weightedByNearness(List<SlotBox> candidates, Vec2 cursor, Rng rng) {
		double nearest = Double.MAX_VALUE;
		for (SlotBox box : candidates) {
			nearest = Math.min(nearest, box.bounds().center().distanceTo(cursor));
		}
		double[] weights = new double[candidates.size()];
		double total = 0;
		for (int i = 0; i < weights.length; i++) {
			SlotBox box = candidates.get(i);
			double extra = box.bounds().center().distanceTo(cursor) - nearest;
			weights[i] = Math.pow(0.5, extra / Math.max(1, box.bounds().width() * 0.8));
			total += weights[i];
		}
		double pick = rng.unit() * total;
		for (int i = 0; i < weights.length; i++) {
			pick -= weights[i];
			if (pick <= 0) {
				return candidates.get(i);
			}
		}
		return candidates.get(candidates.size() - 1);
	}

	// ---- timing -------------------------------------------------------------------

	private double sample(Settings s, me.vexmc.xelautototem.kernel.config.Option.Number option) {
		return timing.sample(s, option);
	}

	private double gap(Settings s) {
		return sample(s, Options.KEY_GAP);
	}

	private double dwell(Settings s) {
		return sample(s, Options.DWELL);
	}

	private static void applyBudget(Plan plan, Settings s) {
		int budget = s.get(Options.BUDGET);
		double total = plan.pauseTotal();
		if (budget > 0 && total > budget) {
			plan.scalePauses(budget / total);
		}
	}
}
