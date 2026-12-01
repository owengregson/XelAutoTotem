package me.vexmc.xelautototem.kernel.port;

import me.vexmc.xelautototem.kernel.port.GamePort.Item;
import me.vexmc.xelautototem.kernel.util.Rect;

/**
 * One slot of the open container screen.
 *
 * @param screenSlot     the slot's number in the open screen
 * @param inventoryIndex its inventory index when it belongs to the player's
 *                       inventory, otherwise -1 (chest contents, crafting grid, armour)
 * @param bounds         the slot's clickable area in window coordinates
 * @param item           what it holds
 */
public record SlotBox(int screenSlot, int inventoryIndex, Rect bounds, Item item) {
	public boolean isPlayerStorage() {
		return inventoryIndex >= 0 && inventoryIndex < GamePort.STORAGE_SIZE;
	}

	public boolean isHotbar() {
		return inventoryIndex >= 0 && inventoryIndex < GamePort.HOTBAR_SIZE;
	}

	public boolean isOffhand() {
		return inventoryIndex == GamePort.OFFHAND;
	}
}
