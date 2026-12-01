package me.vexmc.xelautototem.kernel.engine;

/** What the engine is trying to bring about, most urgent first. */
public enum Goal {
	/** Get a totem into the off hand. */
	TOTEM("totem to off hand"),
	/** Put back the item that a totem displaced, now that the danger is over. */
	RESTORE("item back to off hand"),
	/** Move spare totems onto the hotbar. */
	RESTOCK("restock hotbar");

	private final String label;

	Goal(String label) {
		this.label = label;
	}

	public String label() {
		return label;
	}
}
