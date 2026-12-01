package me.vexmc.xelautototem.kernel.port;

import java.util.List;

/**
 * Everything the kernel needs from the running game, and everything it may do
 * to it.
 *
 * This interface is the seam between the version-blind engine and Minecraft.
 * Each adapter implements it against one game version; the engine, its tests
 * and its simulated game only ever see this.
 *
 * <h2>Slot numbering</h2>
 *
 * Two numberings appear here, and they must not be mixed up:
 *
 * <ul>
 * <li><b>Inventory index</b>: a position in the player's own inventory, the
 * same on every screen. 0 to 8 is the hotbar from left to right, 9 to 35 the
 * three main rows, and {@link #OFFHAND} the off hand.</li>
 * <li><b>Screen slot</b>: a position in whatever container screen is open
 * right now. It only means something while that screen is open, and it is what
 * the game itself uses to say which slot is under the cursor.</li>
 * </ul>
 *
 * <h2>Threading</h2>
 *
 * Every method is called on the client thread.
 */
public interface GamePort {
	/** Inventory index of the off hand. */
	int OFFHAND = 40;
	/** Number of hotbar slots. */
	int HOTBAR_SIZE = 9;
	/** Inventory indices 0 (inclusive) to this (exclusive) are the hotbar and main rows. */
	int STORAGE_SIZE = 36;

	// ---- clock ---------------------------------------------------------------

	/** A monotonic clock in nanoseconds. Only differences are meaningful. */
	long nanoTime();

	// ---- session -------------------------------------------------------------

	/** True while there is a world and a local player that is alive. */
	boolean inWorld();

	/** True in survival and adventure. Totems mean nothing in creative or spectator. */
	boolean survivalLike();

	/** True while a single-player game is paused. Ticks stop but frames keep coming. */
	boolean paused();

	boolean windowFocused();

	// ---- player --------------------------------------------------------------

	/** Health plus absorption, in half hearts. */
	float effectiveHealth();

	/** Blocks fallen so far in the current fall. */
	double fallDistance();

	/** True while flying with an elytra. */
	boolean gliding();

	/**
	 * Distance in blocks from the player to the nearest threat of the given
	 * kind, or {@link Double#POSITIVE_INFINITY} when there is none within
	 * {@code radius}.
	 */
	double nearestThreat(Threat kind, double radius);

	// ---- inventory -----------------------------------------------------------

	/** The hotbar slot (0 to 8) the player is holding. */
	int selectedSlot();

	/** What sits at an inventory index. */
	Item itemAt(int inventoryIndex);

	/**
	 * A string that identifies the stack at an inventory index well enough to
	 * recognise the same item later (id plus whatever distinguishes two stacks
	 * of that id), or an empty string for an empty slot.
	 */
	String itemKey(int inventoryIndex);

	/** What the cursor is carrying inside a container screen. {@link Item#EMPTY} outside one. */
	Item carried();

	// ---- screen --------------------------------------------------------------

	Screen screen();

	/**
	 * The slots of the open container screen, with their position in the
	 * window. Empty when {@link #screen()} is neither {@link Screen#INVENTORY}
	 * nor {@link Screen#CONTAINER}.
	 */
	List<SlotBox> slots();

	/** Screen slot under the cursor as the game currently sees it, or -1. */
	int hoveredSlot();

	/** Cursor position in window coordinates, the same space as {@link SlotBox}. */
	double cursorX();

	double cursorY();

	// ---- actions without a screen --------------------------------------------

	/** Holds another hotbar slot, as a number key or the scroll wheel would. */
	void selectSlot(int hotbarSlot);

	/** Presses swap-hands outside any screen: main hand and off hand trade items. */
	void swapHands();

	/** Opens the player's inventory screen, as the inventory key would. */
	void openInventory();

	/**
	 * Swaps the stack at an inventory index with the off hand
	 * ({@code hotbarSlot} = -1) or with a hotbar slot (0 to 8) by sending the
	 * container click directly, without any screen. Works whatever is open.
	 */
	void silentSwap(int inventoryIndex, int hotbarSlot);

	// ---- actions inside a container screen -------------------------------------

	/** Moves the real cursor. */
	void moveCursor(double x, double y);

	/**
	 * Starts or stops shutting the player's own mouse out of the game.
	 *
	 * While captured, movement, buttons and the wheel of the physical mouse do
	 * not reach the game; only {@link #moveCursor} does. The engine keeps
	 * asking for the capture every frame it needs it, and an adapter lets it
	 * lapse by itself shortly after the last request, so a capture can never
	 * be left on by accident.
	 */
	void captureMouse(boolean capture);

	/** Presses the swap-hands key with the cursor where it is. The slot under it trades with the off hand. */
	void pressSwapKey();

	/** Presses a hotbar number key with the cursor where it is. The slot under it trades with that hotbar slot. */
	void pressHotbarKey(int hotbarSlot);

	/** A left click, press and release, with the cursor where it is. */
	void click();

	/** Closes the open screen, as Escape would. */
	void closeScreen();

	// ---- feedback ------------------------------------------------------------

	/** Shows a line above the hotbar. */
	void actionBar(String text);

	/** Prints a line in chat, visible only to the player. */
	void chat(String text);

	void play(Cue cue);

	// ---- vocabulary ----------------------------------------------------------

	/** The only distinctions the engine draws between items. */
	enum Item {
		EMPTY, TOTEM, OTHER
	}

	/** What is on screen, as far as the engine cares. */
	enum Screen {
		/** Nothing: the player is in the world with the mouse grabbed. */
		NONE,
		/** The player's own survival inventory, the one with the off-hand slot. */
		INVENTORY,
		/** Any other container that shows the player's inventory: chests, furnaces and so on. */
		CONTAINER,
		/** Anything else: chat, menus, the creative inventory, another mod's screen. */
		OTHER
	}

	enum Threat {
		END_CRYSTAL, EXPLOSIVE
	}

	enum Cue {
		/** Totem count has reached the warning level. */
		LOW,
		/** No totems left. */
		OUT,
		/** A button in the settings screen. */
		CLICK
	}
}
