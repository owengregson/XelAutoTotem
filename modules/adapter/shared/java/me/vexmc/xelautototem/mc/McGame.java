package me.vexmc.xelautototem.mc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;

import com.mojang.blaze3d.platform.Window;

import me.vexmc.xelautototem.kernel.port.GamePort;
import me.vexmc.xelautototem.kernel.port.SlotBox;
import me.vexmc.xelautototem.kernel.util.Rect;
import me.vexmc.xelautototem.mixin.ContainerScreenAccessor;
import me.vexmc.xelautototem.mc.seam.Clicks;
import me.vexmc.xelautototem.mc.seam.Cursors;
import me.vexmc.xelautototem.mc.seam.Hotbar;
import me.vexmc.xelautototem.mc.seam.Messages;
import me.vexmc.xelautototem.mc.seam.MouseFeed;
import me.vexmc.xelautototem.mc.seam.Screens;
import me.vexmc.xelautototem.mc.seam.Threats;
import me.vexmc.xelautototem.mc.seam.Totems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Minecraft, as the kernel sees it.
 *
 * Every action here does what the vanilla client does for the corresponding
 * input, through the same code paths: the held slot is changed on the
 * inventory and synced by the game on its next tick, swap-hands sends the
 * packet the key sends, an inventory key press goes through the open screen's
 * own click handler, and the cursor is moved for real.
 */
final class McGame implements GamePort {
	/** Button number the game uses for "swap with the off hand" in a container click. */
	private static final int OFFHAND_BUTTON = 40;
	private static final int SLOT_SIZE = 16;

	private final Minecraft mc = Minecraft.getInstance();
	private BooleanSupplier anyDeathProtection = () -> true;

	private BooleanSupplier movePointer = () -> true;

	void movePointer(BooleanSupplier supplier) {
		this.movePointer = supplier;
	}

	void anyDeathProtection(BooleanSupplier supplier) {
		this.anyDeathProtection = supplier;
	}

	// ---- clock and session -----------------------------------------------------

	@Override
	public long nanoTime() {
		return System.nanoTime();
	}

	@Override
	public boolean inWorld() {
		LocalPlayer player = mc.player;
		return player != null && mc.level != null && mc.gameMode != null && player.isAlive();
	}

	@Override
	public boolean survivalLike() {
		return mc.gameMode != null && mc.gameMode.getPlayerMode().isSurvival();
	}

	@Override
	public boolean paused() {
		return mc.isPaused();
	}

	@Override
	public boolean windowFocused() {
		return mc.isWindowActive();
	}

	// ---- player ------------------------------------------------------------------

	@Override
	public float effectiveHealth() {
		return mc.player.getHealth() + mc.player.getAbsorptionAmount();
	}

	@Override
	public double fallDistance() {
		return mc.player.fallDistance;
	}

	@Override
	public boolean gliding() {
		return mc.player.isFallFlying();
	}

	@Override
	public double nearestThreat(Threat kind, double radius) {
		double best = radius * radius;
		boolean found = false;
		for (Entity entity : mc.level.entitiesForRendering()) {
			boolean matches = kind == Threat.END_CRYSTAL
					? entity instanceof EndCrystal
					: entity instanceof PrimedTnt || entity instanceof Creeper || Threats.isTntMinecart(entity);
			if (!matches) {
				continue;
			}
			double distance = mc.player.distanceToSqr(entity);
			if (distance <= best) {
				best = distance;
				found = true;
			}
		}
		return found ? Math.sqrt(best) : Double.POSITIVE_INFINITY;
	}

	// ---- inventory ---------------------------------------------------------------

	@Override
	public int selectedSlot() {
		return Hotbar.selected(mc.player.getInventory());
	}

	@Override
	public Item itemAt(int inventoryIndex) {
		// Inventory.getItem covers the off hand too: index 40 on every version.
		return classify(mc.player.getInventory().getItem(inventoryIndex));
	}

	@Override
	public String itemKey(int inventoryIndex) {
		if (inventoryIndex < 0) {
			return "";
		}
		ItemStack stack = mc.player.getInventory().getItem(inventoryIndex);
		if (stack.isEmpty()) {
			return "";
		}
		return stack.getItem().getDescriptionId() + "*" + stack.getCount() + "@" + stack.getDamageValue();
	}

	@Override
	public Item carried() {
		return classify(mc.player.containerMenu.getCarried());
	}

	private Item classify(ItemStack stack) {
		if (stack.isEmpty()) {
			return Item.EMPTY;
		}
		return Totems.isTotem(stack, anyDeathProtection.getAsBoolean()) ? Item.TOTEM : Item.OTHER;
	}

	// ---- screen ------------------------------------------------------------------

	@Override
	public Screen screen() {
		net.minecraft.client.gui.screens.Screen current = Screens.current(mc);
		if (current == null) {
			return Screen.NONE;
		}
		if (current instanceof InventoryScreen) {
			return Screen.INVENTORY;
		}
		if (current instanceof AbstractContainerScreen && !(current instanceof CreativeModeInventoryScreen)) {
			return Screen.CONTAINER;
		}
		return Screen.OTHER;
	}

	private AbstractContainerScreen<?> containerScreen() {
		net.minecraft.client.gui.screens.Screen current = Screens.current(mc);
		return current instanceof AbstractContainerScreen && !(current instanceof CreativeModeInventoryScreen)
				? (AbstractContainerScreen<?>) current
				: null;
	}

	@Override
	public List<SlotBox> slots() {
		AbstractContainerScreen<?> screen = containerScreen();
		if (screen == null) {
			return Collections.emptyList();
		}
		ContainerScreenAccessor accessor = (ContainerScreenAccessor) screen;
		Window window = mc.getWindow();
		// The cursor lives in window coordinates; slots are laid out in GUI-scaled
		// ones. This ratio is the GUI scale on most systems but not on HiDPI
		// displays, where the framebuffer is larger than the window.
		double scaleX = window.getScreenWidth() / (double) window.getGuiScaledWidth();
		double scaleY = window.getScreenHeight() / (double) window.getGuiScaledHeight();
		Inventory inventory = mc.player.getInventory();
		List<SlotBox> boxes = new ArrayList<>();
		for (Slot slot : screen.getMenu().slots) {
			if (!slot.isActive()) {
				continue;
			}
			int inventoryIndex = slot.container == inventory ? slot.getContainerSlot() : -1;
			Rect bounds = new Rect(
					(accessor.xelautototem$leftPos() + slot.x) * scaleX,
					(accessor.xelautototem$topPos() + slot.y) * scaleY,
					SLOT_SIZE * scaleX,
					SLOT_SIZE * scaleY);
			boxes.add(new SlotBox(slot.index, inventoryIndex, bounds, classify(slot.getItem())));
		}
		return boxes;
	}

	@Override
	public int hoveredSlot() {
		AbstractContainerScreen<?> screen = containerScreen();
		if (screen == null) {
			return -1;
		}
		Slot hovered = ((ContainerScreenAccessor) screen).xelautototem$hoveredSlot();
		return hovered == null ? -1 : hovered.index;
	}

	@Override
	public double cursorX() {
		return mc.mouseHandler.xpos();
	}

	@Override
	public double cursorY() {
		return mc.mouseHandler.ypos();
	}

	// ---- actions without a screen --------------------------------------------------

	@Override
	public void selectSlot(int hotbarSlot) {
		Hotbar.select(mc.player.getInventory(), hotbarSlot);
	}

	@Override
	public void swapHands() {
		// What the swap-hands key does in Minecraft.handleKeybinds.
		if (!mc.player.isSpectator()) {
			mc.player.connection.send(new ServerboundPlayerActionPacket(
					ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ZERO, Direction.DOWN));
		}
	}

	@Override
	public void openInventory() {
		// What the inventory key does in Minecraft.handleKeybinds, including the
		// case of riding something with its own inventory.
		if (mc.gameMode.isServerControlledInventory()) {
			mc.player.sendOpenInventory();
		} else {
			mc.getTutorial().onOpenInventory();
			Screens.show(mc, new InventoryScreen(mc.player));
		}
	}

	@Override
	public void silentSwap(int inventoryIndex, int hotbarSlot) {
		// The click must name the container that is open on the server right now.
		// With no screen that is the player's own inventory; inside a chest it
		// is the chest, whose slot numbers differ.
		AbstractContainerMenu menu = mc.player.containerMenu;
		Inventory inventory = mc.player.getInventory();
		for (Slot slot : menu.slots) {
			if (slot.container == inventory && slot.getContainerSlot() == inventoryIndex) {
				Clicks.swapDirect(mc, menu.containerId, slot.index, hotbarSlot < 0 ? OFFHAND_BUTTON : hotbarSlot);
				return;
			}
		}
	}

	// ---- actions inside a container screen -------------------------------------------

	@Override
	public void moveCursor(double x, double y) {
		// Move the pointer the player sees, if they want that, then make sure the
		// game knows. The pointer belongs to the whole session, not to this
		// window, so moving it is visible everywhere; that is why it can be
		// switched off. The second half is flagged so that a capture does not
		// block our own move.
		if (movePointer.getAsBoolean()) {
			Cursors.warp(mc.getWindow(), x, y);
		}
		Hooks.feeding(true);
		try {
			MouseFeed.moved(mc, x, y);
		} finally {
			Hooks.feeding(false);
		}
	}

	@Override
	public void captureMouse(boolean capture) {
		Hooks.captureMouse(capture);
	}

	@Override
	public void pressSwapKey() {
		pressOnHovered(OFFHAND_BUTTON);
	}

	@Override
	public void pressHotbarKey(int hotbarSlot) {
		pressOnHovered(hotbarSlot);
	}

	/**
	 * What AbstractContainerScreen.checkHotbarKeyPressed does when a hotbar or
	 * swap-hands key is pressed over a slot, minus looking the key up. Going
	 * through the screen's own slotClicked keeps the recipe book and any other
	 * listener on that screen in the loop, and works whatever the player has
	 * bound those keys to.
	 */
	private void pressOnHovered(int button) {
		AbstractContainerScreen<?> screen = containerScreen();
		if (screen == null) {
			return;
		}
		Slot hovered = ((ContainerScreenAccessor) screen).xelautototem$hoveredSlot();
		if (hovered != null && screen.getMenu().getCarried().isEmpty()) {
			Clicks.swapOnScreen(screen, hovered, button);
		}
	}

	@Override
	public void click() {
		AbstractContainerScreen<?> screen = containerScreen();
		if (screen == null) {
			return;
		}
		Slot hovered = ((ContainerScreenAccessor) screen).xelautototem$hoveredSlot();
		if (hovered != null) {
			Clicks.pickupOnScreen(screen, hovered);
		}
	}

	@Override
	public void closeScreen() {
		net.minecraft.client.gui.screens.Screen current = Screens.current(mc);
		if (current != null) {
			current.onClose();
		}
	}

	// ---- feedback ----------------------------------------------------------------------

	@Override
	public void actionBar(String text) {
		if (mc.player != null) {
			Messages.actionBar(mc.player, text);
		}
	}

	@Override
	public void chat(String text) {
		if (mc.player != null) {
			Messages.chat(mc.player, text);
		}
	}

	@Override
	public void play(Cue cue) {
		switch (cue) {
			case LOW:
				mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING, 0.7f));
				break;
			case OUT:
				mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BASS, 0.5f));
				break;
			case CLICK:
			default:
				mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
				break;
		}
	}
}
