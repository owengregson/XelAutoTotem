package me.vexmc.xelautototem.kernel.engine;

/**
 * An item that was swapped out of the off hand to make room for a totem, and
 * where it went.
 *
 * @param key   identifies the item, as given by {@code GamePort.itemKey}
 * @param index the inventory index it now sits at
 */
record Displaced(String key, int index) {
}
