package me.vexmc.xelautototem.kernel.sim;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;

import me.vexmc.xelautototem.kernel.port.GamePort;
import me.vexmc.xelautototem.kernel.port.SlotBox;
import me.vexmc.xelautototem.kernel.util.Rect;

/**
 * A stand-in for Minecraft that follows the rules the engine depends on.
 *
 * It models the parts of the vanilla client and server that decide whether a
 * refill works:
 *
 * <ul>
 * <li>a held-slot change only reaches the server at the start of the next
 * tick, while a swap-hands press goes out at once, so a swap pressed in the
 * same tick as a slot change swaps the <em>old</em> slot;</li>
 * <li>swap-hands outside a screen is not predicted by the client: the
 * inventory only changes when the server's answer arrives, some ticks
 * later;</li>
 * <li>clicks and key presses inside a container screen are predicted at
 * once;</li>
 * <li>the game learns where the cursor is late: a new position reaches it
 * through the event queue two frames after it was set, and the slot under the
 * cursor is worked out from that when a frame is drawn;</li>
 * <li>opening the inventory puts the cursor in the middle of the window;</li>
 * <li>while the mouse is captured, the game only hears of positions the mod
 * wrote, whatever the player's hand does to the pointer.</li>
 * </ul>
 *
 * Geometry is the vanilla inventory screen at GUI scale 2 in a 1280 by 720
 * window.
 */
public final class FakeGame implements GamePort {
	public static final int WINDOW_WIDTH = 1280;
	public static final int WINDOW_HEIGHT = 720;
	private static final int SCALE = 2;
	private static final int LEFT = (WINDOW_WIDTH / SCALE - 176) / 2;
	private static final int TOP = (WINDOW_HEIGHT / SCALE - 166) / 2;

	// ---- state the tests set up ------------------------------------------------

	public final Item[] items = new Item[41];
	public final String[] keys = new String[41];
	public int selected;
	public Item carried = Item.EMPTY;
	public String carriedKey = "";
	public Screen screen = Screen.NONE;
	public boolean inWorld = true;
	public boolean survival = true;
	public boolean paused;
	public boolean focused = true;
	public float health = 20;
	public double fall;
	public boolean gliding;
	public double crystalDistance = Double.POSITIVE_INFINITY;
	public double explosiveDistance = Double.POSITIVE_INFINITY;
	/** Where the operating system has the cursor. Tests move this to play the player's hand. */
	public double cursorX = WINDOW_WIDTH / 2.0;
	public double cursorY = WINDOW_HEIGHT / 2.0;
	/** Frames between the cursor moving and the game knowing. */
	public int cursorDelayFrames = 2;

	/** Ticks between a swap-hands press and the inventory changing. */
	public int latencyTicks = 2;
	/** The server silently ignores this many swap-hands presses. */
	public int dropSwaps;

	// ---- bookkeeping -----------------------------------------------------------

	public final List<String> log = new ArrayList<>();
	public final List<double[]> cursorTrail = new ArrayList<>();
	private long nanos = 1_000_000_000L;
	private int serverSelected;
	private int hovered = -1;
	private final Deque<int[]> pendingSwaps = new ArrayDeque<>();
	private final Deque<double[]> cursorInTransit = new ArrayDeque<>();
	private double seenX = WINDOW_WIDTH / 2.0;
	private double seenY = WINDOW_HEIGHT / 2.0;
	private double writtenX = WINDOW_WIDTH / 2.0;
	private double writtenY = WINDOW_HEIGHT / 2.0;
	/** True while the engine has the player's mouse shut out. */
	public boolean captured;
	/** How many frames in a row the capture has not been asked for. */
	private int framesSinceCapture;

	public FakeGame() {
		Arrays.fill(items, Item.EMPTY);
		Arrays.fill(keys, "");
	}

	// ---- test helpers ----------------------------------------------------------

	public FakeGame put(int index, Item item) {
		items[index] = item;
		keys[index] = item == Item.EMPTY ? "" : item == Item.TOTEM ? "minecraft:totem_of_undying" : "minecraft:shield";
		return this;
	}

	public FakeGame put(int index, String key) {
		items[index] = Item.OTHER;
		keys[index] = key;
		return this;
	}

	/** The totem in the off hand is used up, as on a pop. */
	public void popOffhand() {
		put(OFFHAND, Item.EMPTY);
	}

	public void advance(long byNanos) {
		nanos += byNanos;
	}

	/** Start of a client tick: the held slot is synced and due server answers arrive. */
	public void tick() {
		serverSelected = selected;
		for (int i = pendingSwaps.size(); i > 0; i--) {
			int[] swap = pendingSwaps.removeFirst();
			if (--swap[1] > 0) {
				pendingSwaps.addLast(swap);
				continue;
			}
			swapSlots(swap[0], OFFHAND);
		}
	}

	/**
	 * A frame is drawn: cursor events that have made it through the queue are
	 * delivered, and the game works out which slot is under the cursor as it
	 * now believes it to be.
	 */
	public void render() {
		// A capture nobody keeps asking for lapses by itself, as in the adapter.
		if (captured && ++framesSinceCapture > 30) {
			captured = false;
		}
		// Captured: only what the mod wrote reaches the game. Otherwise the
		// pointer's real position does, hand movements included.
		cursorInTransit.addLast(captured ? new double[] {writtenX, writtenY} : new double[] {cursorX, cursorY});
		while (cursorInTransit.size() > cursorDelayFrames) {
			double[] arrived = cursorInTransit.removeFirst();
			seenX = arrived[0];
			seenY = arrived[1];
		}
		hovered = -1;
		if (screen == Screen.INVENTORY || screen == Screen.CONTAINER) {
			for (SlotBox box : slots()) {
				if (box.bounds().contains(seenX, seenY)) {
					hovered = box.screenSlot();
				}
			}
		}
	}

	public int count(String action) {
		int n = 0;
		for (String line : log) {
			if (line.startsWith(action)) {
				n++;
			}
		}
		return n;
	}

	private void swapSlots(int a, int b) {
		Item item = items[a];
		String key = keys[a];
		items[a] = items[b];
		keys[a] = keys[b];
		items[b] = item;
		keys[b] = key;
	}

	private int inventoryIndexOf(int screenSlot) {
		if (screenSlot >= 9 && screenSlot <= 35) {
			return screenSlot;
		}
		if (screenSlot >= 36 && screenSlot <= 44) {
			return screenSlot - 36;
		}
		if (screenSlot == 45) {
			return OFFHAND;
		}
		return -1;
	}

	// ---- GamePort: state -------------------------------------------------------

	@Override
	public long nanoTime() {
		return nanos;
	}

	@Override
	public boolean inWorld() {
		return inWorld;
	}

	@Override
	public boolean survivalLike() {
		return survival;
	}

	@Override
	public boolean paused() {
		return paused;
	}

	@Override
	public boolean windowFocused() {
		return focused;
	}

	@Override
	public float effectiveHealth() {
		return health;
	}

	@Override
	public double fallDistance() {
		return fall;
	}

	@Override
	public boolean gliding() {
		return gliding;
	}

	@Override
	public double nearestThreat(Threat kind, double radius) {
		double distance = kind == Threat.END_CRYSTAL ? crystalDistance : explosiveDistance;
		return distance <= radius ? distance : Double.POSITIVE_INFINITY;
	}

	@Override
	public int selectedSlot() {
		return selected;
	}

	@Override
	public Item itemAt(int inventoryIndex) {
		return items[inventoryIndex];
	}

	@Override
	public String itemKey(int inventoryIndex) {
		return inventoryIndex < 0 ? "" : keys[inventoryIndex];
	}

	@Override
	public Item carried() {
		return carried;
	}

	@Override
	public Screen screen() {
		return screen;
	}

	@Override
	public List<SlotBox> slots() {
		List<SlotBox> out = new ArrayList<>();
		if (screen != Screen.INVENTORY && screen != Screen.CONTAINER) {
			return out;
		}
		for (int row = 0; row < 3; row++) {
			for (int col = 0; col < 9; col++) {
				int index = 9 + row * 9 + col;
				out.add(box(index, index, 8 + col * 18, 84 + row * 18));
			}
		}
		for (int col = 0; col < 9; col++) {
			out.add(box(36 + col, col, 8 + col * 18, 142));
		}
		if (screen == Screen.INVENTORY) {
			out.add(box(45, OFFHAND, 77, 62));
		}
		return out;
	}

	private SlotBox box(int screenSlot, int inventoryIndex, int x, int y) {
		Rect bounds = new Rect((LEFT + x) * SCALE, (TOP + y) * SCALE, 16 * SCALE, 16 * SCALE);
		return new SlotBox(screenSlot, inventoryIndex, bounds, items[inventoryIndex]);
	}

	@Override
	public int hoveredSlot() {
		return hovered;
	}

	@Override
	public double cursorX() {
		return seenX;
	}

	@Override
	public double cursorY() {
		return seenY;
	}

	// ---- GamePort: actions -----------------------------------------------------

	@Override
	public void selectSlot(int hotbarSlot) {
		require(screen == Screen.NONE, "selectSlot with a screen open");
		selected = hotbarSlot;
		log.add("select " + hotbarSlot);
	}

	@Override
	public void swapHands() {
		require(screen == Screen.NONE, "swapHands with a screen open");
		log.add("swapHands server-slot=" + serverSelected);
		if (dropSwaps > 0) {
			dropSwaps--;
			return;
		}
		pendingSwaps.addLast(new int[] {serverSelected, Math.max(1, latencyTicks)});
	}

	@Override
	public void openInventory() {
		require(screen == Screen.NONE, "openInventory with a screen open");
		screen = Screen.INVENTORY;
		// The game centres the cursor itself and knows that at once.
		cursorX = WINDOW_WIDTH / 2.0;
		cursorY = WINDOW_HEIGHT / 2.0;
		seenX = cursorX;
		seenY = cursorY;
		writtenX = cursorX;
		writtenY = cursorY;
		cursorInTransit.clear();
		log.add("open");
	}

	@Override
	public void silentSwap(int inventoryIndex, int hotbarSlot) {
		log.add("silent " + inventoryIndex + "->" + (hotbarSlot < 0 ? "offhand" : "hotbar" + hotbarSlot));
		swapSlots(inventoryIndex, hotbarSlot < 0 ? OFFHAND : hotbarSlot);
	}

	@Override
	public void moveCursor(double x, double y) {
		require(screen != Screen.NONE, "moveCursor without a screen");
		require(focused, "moveCursor while unfocused");
		cursorX = x;
		cursorY = y;
		writtenX = x;
		writtenY = y;
		cursorTrail.add(new double[] {nanos / 1_000_000.0, x, y});
	}

	@Override
	public void captureMouse(boolean capture) {
		require(!capture || screen != Screen.NONE, "captureMouse without a screen");
		if (capture != captured) {
			log.add(capture ? "capture" : "release");
		}
		captured = capture;
		framesSinceCapture = 0;
		if (capture) {
			writtenX = seenX;
			writtenY = seenY;
		}
	}

	@Override
	public void pressSwapKey() {
		log.add("key swap hovered=" + hovered);
		int index = inventoryIndexOf(hovered);
		if (index >= 0 && index != OFFHAND && carried == Item.EMPTY) {
			swapSlots(index, OFFHAND);
		}
	}

	@Override
	public void pressHotbarKey(int hotbarSlot) {
		log.add("key hotbar" + hotbarSlot + " hovered=" + hovered);
		int index = inventoryIndexOf(hovered);
		if (index >= 0 && carried == Item.EMPTY) {
			swapSlots(index, hotbarSlot);
		}
	}

	@Override
	public void click() {
		log.add("click hovered=" + hovered);
		int index = inventoryIndexOf(hovered);
		if (index < 0) {
			return;
		}
		Item slotItem = items[index];
		String slotKey = keys[index];
		items[index] = carried;
		keys[index] = carriedKey;
		carried = slotItem;
		carriedKey = slotKey;
	}

	@Override
	public void closeScreen() {
		require(screen != Screen.NONE, "closeScreen without a screen");
		screen = Screen.NONE;
		hovered = -1;
		log.add("close");
	}

	@Override
	public void actionBar(String text) {
		log.add("actionbar " + text);
	}

	@Override
	public void chat(String text) {
		log.add("chat " + text);
	}

	@Override
	public void play(Cue cue) {
		log.add("cue " + cue);
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError("the engine did something a player could not: " + message);
		}
	}
}
