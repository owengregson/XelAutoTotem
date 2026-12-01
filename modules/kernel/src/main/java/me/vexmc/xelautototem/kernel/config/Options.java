package me.vexmc.xelautototem.kernel.config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import me.vexmc.xelautototem.kernel.config.Choices.BusyPolicy;
import me.vexmc.xelautototem.kernel.config.Choices.HudAnchor;
import me.vexmc.xelautototem.kernel.config.Choices.InventoryMethod;
import me.vexmc.xelautototem.kernel.config.Choices.MouseStyle;
import me.vexmc.xelautototem.kernel.config.Choices.ReplacePolicy;
import me.vexmc.xelautototem.kernel.config.Choices.SlotChoice;
import me.vexmc.xelautototem.kernel.config.Choices.Spread;
import me.vexmc.xelautototem.kernel.config.Choices.UserInput;
import me.vexmc.xelautototem.kernel.config.Choices.Variation;
import me.vexmc.xelautototem.kernel.config.Option.Choice;
import me.vexmc.xelautototem.kernel.config.Option.Number;
import me.vexmc.xelautototem.kernel.config.Option.Slots;
import me.vexmc.xelautototem.kernel.config.Option.Toggle;

/**
 * Every setting the mod has, in the order the settings screen shows them.
 *
 * This list is the whole definition of the configuration: the file format,
 * the defaults, the limits and the screen are derived from it.
 */
public final class Options {
	private static final List<Option<?>> ALL = new ArrayList<>();

	private Options() {
	}

	// ---- General -------------------------------------------------------------

	public static final Toggle ENABLED = toggle(Section.GENERAL, "enabled", "Enabled",
			"Master switch. Off means the mod does nothing at all.", true);

	public static final Toggle HOTBAR_FIRST = toggle(Section.GENERAL, "hotbarFirst", "Prefer hotbar totems",
			"When a totem is on the hotbar, switch to it and press swap-hands. No inventory, and the quickest way a player can re-totem.",
			true);

	public static final Choice<InventoryMethod> INVENTORY_METHOD = choice(Section.GENERAL, "inventoryMethod",
			"Inventory totems", "How a totem that is not on the hotbar gets to the off hand.", InventoryMethod.HOVER_SWAP);

	public static final Toggle RETURN_TO_SLOT = toggle(Section.GENERAL, "returnToSlot", "Return to held slot",
			"After swapping a hotbar totem in, switch back to the slot you were holding. Skipped if you changed slot yourself meanwhile.",
			true);

	public static final Toggle CLOSE_INVENTORY = toggle(Section.GENERAL, "closeInventory", "Close the inventory after",
			"Closes the inventory again when the mod was the one that opened it.", true);

	public static final Choice<BusyPolicy> WHEN_BUSY = choice(Section.GENERAL, "whenScreenOpen", "If a screen is open",
			"What to do when a totem is needed while a chest, your inventory, chat or a menu is already open.",
			BusyPolicy.TAKE_OVER);

	public static final Toggle WHILE_UNFOCUSED = toggle(Section.GENERAL, "whileUnfocused", "Act while unfocused",
			"The cursor is never moved while the game window is in the background. With this on, hotbar and silent swaps still happen there.",
			false);

	// ---- Triggers ------------------------------------------------------------

	public static final Toggle REFILL_EMPTY = toggle(Section.TRIGGERS, "refillEmpty", "Refill an empty off hand",
			"Puts a totem in the off hand whenever it is empty, which is what happens right after a pop.", true);

	public static final Choice<ReplacePolicy> REPLACE = choice(Section.TRIGGERS, "replace", "Replace other items",
			"Whether something else in the off hand, such as a shield, may be swapped out for a totem.",
			ReplacePolicy.NEVER);

	public static final Number DANGER_HEALTH = number(Section.TRIGGERS, "dangerHealth", "Danger: health at or below",
			"Counts hearts and absorption together. 20 is a full bar.", 8, 0, 40, 1, " hp", "Off");

	public static final Number DANGER_FALL = number(Section.TRIGGERS, "dangerFall", "Danger: falling farther than",
			"Blocks fallen so far. A fall of about 23 blocks kills an unarmoured player.", 14, 0, 100, 1, " blocks", "Off");

	public static final Number DANGER_CRYSTALS = number(Section.TRIGGERS, "dangerCrystals", "Danger: end crystal within",
			"Distance to the nearest end crystal.", 6, 0, 16, 1, " blocks", "Off");

	public static final Number DANGER_EXPLOSIVES = number(Section.TRIGGERS, "dangerExplosives",
			"Danger: lit TNT or creeper within", "Distance to the nearest primed TNT, TNT minecart or creeper.", 5, 0, 16, 1,
			" blocks", "Off");

	public static final Toggle DANGER_GLIDING = toggle(Section.TRIGGERS, "dangerGliding", "Danger: while gliding",
			"Treats elytra flight as dangerous.", true);

	public static final Toggle RESTORE_ITEM = toggle(Section.TRIGGERS, "restoreItem", "Put the item back",
			"Once the danger has passed, the item that was swapped out returns to the off hand.", true);

	public static final Number RESTORE_CALM = number(Section.TRIGGERS, "restoreCalm", "Calm before putting it back",
			"How long every danger check must stay clear first.", 4, 1, 30, 1, " s", null);

	// ---- Timing --------------------------------------------------------------

	// Each delay is one typical value. How far a single delay strays from it is
	// set once, for all of them, by VARIATION.

	public static final Number REACTION = number(Section.TIMING, "reaction", "Reaction",
			"From the moment a totem is needed to the first key press.", 175, 0, 1000, 5, " ms", null);

	public static final Number KEY_GAP = number(Section.TIMING, "keyGap", "Between keys",
			"Between selecting a slot, pressing swap-hands and switching back. The game needs one tick (50 ms) here whatever you set.",
			80, 0, 400, 5, " ms", null);

	public static final Number INVENTORY_OPEN = number(Section.TIMING, "inventoryOpen", "Inventory opens",
			"After the inventory opens, before the cursor starts to move.", 115, 0, 600, 5, " ms", null);

	public static final Number DWELL = number(Section.TIMING, "dwell", "Hover",
			"How long the cursor rests on a slot before the key or click.", 75, 0, 400, 5, " ms", null);

	public static final Number CLOSE = number(Section.TIMING, "close", "Before closing",
			"After the last action inside the inventory, before it closes.", 135, 0, 800, 5, " ms", null);

	public static final Choice<Variation> VARIATION = choice(Section.TIMING, "variation", "Spread",
			"How far a single delay may stray from its number. The range each delay lands in is shown beside it.",
			Variation.NATURAL);

	public static final Choice<Spread> SPREAD = choice(Section.TIMING, "spread", "Shape",
			"How delays are distributed inside their band.", Spread.HUMAN);

	public static final Number LAPSE = number(Section.TIMING, "lapse", "Slow moments",
			"How often a reaction takes roughly twice as long, as when attention slips.", 4, 0, 30, 1, "%", "Never");

	public static final Number BUDGET = number(Section.TIMING, "budget", "Longest refill",
			"Caps the delays of one refill added together. If the delays drawn come to more, all of them are shortened in proportion. Cursor travel is not counted.",
			0, 0, 3000, 50, " ms", "Off");

	// ---- Mouse ---------------------------------------------------------------

	public static final Choice<MouseStyle> MOUSE_STYLE = choice(Section.MOUSE, "style", "Movement",
			"The kind of path the cursor follows.", MouseStyle.HUMAN);

	public static final Number MOUSE_SPEED = number(Section.MOUSE, "speed", "Speed",
			"100% is a quick, practised hand. Travel time still grows with distance and shrinks with slot size.", 100, 30, 400,
			5, "%", null);

	public static final Number MOUSE_CURVE = number(Section.MOUSE, "curve", "Curvature",
			"How much the path bows away from a straight line.", 100, 0, 250, 5, "%", "Straight");

	public static final Number MOUSE_TREMOR = number(Section.MOUSE, "tremor", "Hand tremor",
			"Small wobble along the way. It fades out as the cursor settles.", 100, 0, 250, 5, "%", "None");

	public static final Number MOUSE_OVERSHOOT = number(Section.MOUSE, "overshoot", "Overshoot",
			"How often a long, fast movement runs past the slot and comes back.", 18, 0, 60, 1, "%", "Never");

	public static final Number MOUSE_SCATTER = number(Section.MOUSE, "scatter", "Aim scatter",
			"How far from the centre of the slot the cursor may land. It always lands inside.", 55, 0, 100, 5, "%",
			"Dead centre");

	public static final Toggle MOUSE_CAPTURE = toggle(Section.MOUSE, "capture", "Ignore my mouse meanwhile",
			"While the mod is moving the cursor, your own mouse movement, clicks and scrolling are not passed to the game, so nothing can knock the cursor off course. The keyboard still works.",
			true);

	public static final Choice<UserInput> MOUSE_USER = choice(Section.MOUSE, "userInput", "If you move the mouse",
			"What your own mouse movement does while the cursor is being driven. Only matters with the option above switched off.",
			UserInput.BLEND);

	public static final Toggle MOUSE_POINTER = toggle(Section.MOUSE, "movePointer", "Move the real pointer",
			"On: the pointer you see travels with the cursor. Off: the game is still told where the cursor is, so slots highlight and the swap works, but the pointer on your screen stays where it is.",
			true);

	public static final Choice<SlotChoice> SLOT_CHOICE = choice(Section.MOUSE, "slotChoice", "Which totem",
			"The totem picked when the inventory holds more than one.", SlotChoice.NEAR);

	// ---- Hotbar --------------------------------------------------------------

	public static final Toggle RESTOCK = toggle(Section.HOTBAR, "restock", "Keep totems on the hotbar",
			"Moves spare totems from the inventory onto the hotbar so the next one is a key press away.", true);

	public static final Number RESTOCK_COUNT = number(Section.HOTBAR, "count", "How many",
			"The number of hotbar totems to keep, not counting the one in your off hand.", 1, 1, 9, 1, "", null);

	public static final Slots RESTOCK_SLOTS = slots(Section.HOTBAR, "slots", "Allowed slots",
			"Hotbar slots a totem may be put in. They are filled from the left.", Slots.ALL);

	public static final Toggle RESTOCK_DISPLACE = toggle(Section.HOTBAR, "displace", "Displace other items",
			"Off: only empty slots are used. On: an item in an allowed slot is moved into the inventory to make room.",
			false);

	public static final Number RESTOCK_CALM = number(Section.HOTBAR, "calm", "Calm before restocking",
			"Restocking opens your inventory, so it waits until this long after your last pop.", 3, 0, 30, 1, " s", "None");

	// ---- Display -------------------------------------------------------------

	public static final Toggle HUD = toggle(Section.HUD, "enabled", "Totem counter",
			"Shows how many totems you are carrying.", true);

	public static final Choice<HudAnchor> HUD_ANCHOR = choice(Section.HUD, "anchor", "Position",
			"Where the counter sits.", HudAnchor.HOTBAR_RIGHT);

	public static final Toggle HUD_ACTIVITY = toggle(Section.HUD, "activity", "Show activity",
			"A small marker next to the counter while the mod is waiting or working.", true);

	public static final Number HUD_LOW = number(Section.HUD, "lowWarning", "Low-totem warning",
			"The counter turns red at or below this many totems.", 2, 0, 10, 1, "", "Off");

	public static final Toggle ALERT_SOUND = toggle(Section.HUD, "alertSound", "Warning sound",
			"Plays a note when you drop to the warning level and again when you run out.", true);

	public static final Toggle ANNOUNCE = toggle(Section.HUD, "announce", "Announce toggles",
			"Shows a line above the hotbar when the mod is switched on or off by key.", true);

	// ---- Advanced ------------------------------------------------------------

	public static final Number CONFIRM_TIMEOUT = number(Section.ADVANCED, "confirmTimeout", "Confirmation wait",
			"How long to wait for the totem to show up in the off hand before trying again. Raise it on a laggy server.", 800,
			200, 3000, 50, " ms", null);

	public static final Number RETRIES = number(Section.ADVANCED, "retries", "Retries",
			"How many more attempts a failed refill gets before the mod gives up until something changes.", 3, 0, 8, 1, "",
			"None");

	public static final Toggle ANY_DEATH_PROTECTION = toggle(Section.ADVANCED, "anyDeathProtection",
			"Any death-protecting item",
			"On 1.21.2 and later, counts every item that saves you from death, not only the Totem of Undying.", true);

	public static final Toggle UPDATE_CHECK = toggle(Section.ADVANCED, "updateCheck", "Check for updates",
			"Asks GitHub once per launch whether a newer release exists. Nothing else is ever sent anywhere.", true);

	public static final Toggle DEBUG = toggle(Section.ADVANCED, "debug", "Debug overlay",
			"Shows what the engine is doing, step by step, in the corner of the screen.", false);

	static {
		// Greying-out rules: an option is relevant only while it can change behaviour.
		CLOSE_INVENTORY.when(s -> s.get(INVENTORY_METHOD).usesCursor());
		RETURN_TO_SLOT.when(s -> s.get(HOTBAR_FIRST) || s.get(INVENTORY_METHOD) == InventoryMethod.VIA_HOTBAR);
		for (Option<?> danger : List.of(DANGER_HEALTH, DANGER_FALL, DANGER_CRYSTALS, DANGER_EXPLOSIVES, DANGER_GLIDING,
				RESTORE_ITEM)) {
			danger.when(s -> s.get(REPLACE) == ReplacePolicy.IN_DANGER);
		}
		RESTORE_CALM.when(s -> s.get(REPLACE) == ReplacePolicy.IN_DANGER && s.get(RESTORE_ITEM));
		for (Option<?> cursor : List.of(INVENTORY_OPEN, DWELL, CLOSE, MOUSE_STYLE, MOUSE_CAPTURE, MOUSE_POINTER,
				SLOT_CHOICE)) {
			cursor.when(s -> s.get(INVENTORY_METHOD).usesCursor());
		}
		MOUSE_USER.when(s -> s.get(INVENTORY_METHOD).usesCursor() && !s.get(MOUSE_CAPTURE));
		for (Option<?> shape : List.of(MOUSE_SPEED, MOUSE_SCATTER)) {
			shape.when(s -> s.get(INVENTORY_METHOD).usesCursor() && s.get(MOUSE_STYLE) != MouseStyle.INSTANT);
		}
		for (Option<?> human : List.of(MOUSE_CURVE, MOUSE_TREMOR, MOUSE_OVERSHOOT)) {
			human.when(s -> s.get(INVENTORY_METHOD).usesCursor() && s.get(MOUSE_STYLE) == MouseStyle.HUMAN);
		}
		for (Option<?> restock : List.of(RESTOCK_COUNT, RESTOCK_SLOTS, RESTOCK_DISPLACE, RESTOCK_CALM)) {
			restock.when(s -> s.get(RESTOCK) && s.get(INVENTORY_METHOD) != InventoryMethod.NONE);
		}
		RESTOCK.when(s -> s.get(INVENTORY_METHOD) != InventoryMethod.NONE);
		for (Option<?> hud : List.of(HUD_ANCHOR, HUD_ACTIVITY, HUD_LOW)) {
			hud.when(s -> s.get(HUD));
		}
	}

	/** All options, in declaration order. */
	public static List<Option<?>> all() {
		return Collections.unmodifiableList(ALL);
	}

	public static List<Option<?>> in(Section section) {
		List<Option<?>> out = new ArrayList<>();
		for (Option<?> option : ALL) {
			if (option.section() == section) {
				out.add(option);
			}
		}
		return out;
	}

	static int count() {
		return ALL.size();
	}

	private static <O extends Option<?>> O register(O option) {
		option.ordinal = ALL.size();
		ALL.add(option);
		return option;
	}

	private static Toggle toggle(Section section, String key, String label, String description, boolean fallback) {
		return register(new Toggle(section, key, label, description, fallback));
	}

	private static Number number(Section section, String key, String label, String description, int fallback, int min,
			int max, int step, String unit, String zeroLabel) {
		return register(new Number(section, key, label, description, fallback, min, max, step, unit, zeroLabel));
	}

	private static <E extends Enum<E> & Labeled> Choice<E> choice(Section section, String key, String label,
			String description, E fallback) {
		return register(new Choice<>(section, key, label, description, fallback));
	}

	private static Slots slots(Section section, String key, String label, String description, int fallback) {
		return register(new Slots(section, key, label, description, fallback));
	}
}
