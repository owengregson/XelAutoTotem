package me.vexmc.xelautototem.kernel.config;

/** Every multiple-choice setting. Kept together so the wording can be read in one place. */
public final class Choices {
	private Choices() {
	}

	/** How a totem that is not on the hotbar reaches the off hand. */
	public enum InventoryMethod implements Labeled {
		HOVER_SWAP("Hover + swap key", "Opens the inventory, moves the cursor onto a totem and presses the swap-hands key."),
		PICK_AND_PLACE("Click and place", "Opens the inventory, picks the totem up and drops it into the off-hand slot."),
		VIA_HOTBAR("Through the hotbar", "Opens the inventory, number-keys the totem onto the hotbar, closes, then swaps it in by hand."),
		SILENT("Silent", "Sends the swap without opening anything. Fastest, and nothing a player could do by hand."),
		NONE("Never", "Totems in the inventory are left alone. Only hotbar totems are used.");

		private final String label;
		private final String hint;

		InventoryMethod(String label, String hint) {
			this.label = label;
			this.hint = hint;
		}

		@Override
		public String label() {
			return label;
		}

		@Override
		public String hint() {
			return hint;
		}

		public boolean usesCursor() {
			return this == HOVER_SWAP || this == PICK_AND_PLACE || this == VIA_HOTBAR;
		}
	}

	/** What to do when a totem is needed while some screen is already open. */
	public enum BusyPolicy implements Labeled {
		TAKE_OVER("Use it", "If the open screen shows your inventory, work inside it. Otherwise wait for it to close."),
		WAIT("Wait", "Do nothing until you close the screen yourself."),
		SILENT("Go silent", "Send the swap behind the open screen.");

		private final String label;
		private final String hint;

		BusyPolicy(String label, String hint) {
			this.label = label;
			this.hint = hint;
		}

		@Override
		public String label() {
			return label;
		}

		@Override
		public String hint() {
			return hint;
		}
	}

	/** Whether an item already in the off hand may be swapped out for a totem. */
	public enum ReplacePolicy implements Labeled {
		NEVER("Never", "Only an empty off hand is refilled. A shield or food you put there stays."),
		IN_DANGER("In danger", "Whatever you hold is swapped for a totem while one of the danger checks below is tripped."),
		ALWAYS("Always", "The off hand always holds a totem while you have one.");

		private final String label;
		private final String hint;

		ReplacePolicy(String label, String hint) {
			this.label = label;
			this.hint = hint;
		}

		@Override
		public String label() {
			return label;
		}

		@Override
		public String hint() {
			return hint;
		}
	}

	/** How far a delay may stray from the typical value set for its step. */
	public enum Variation implements Labeled {
		NONE("None", "Every delay is exactly its number. Nothing a hand could keep up.", 0),
		TIGHT("Tight", "Delays stay within about a fifth of their number, like a player at full focus.", 20),
		NATURAL("Natural", "Delays wander by about two fifths of their number, as a hand's do from one go to the next.", 40),
		LOOSE("Loose", "Delays wander by well over half of their number. Slow ones are much slower.", 60);

		private final String label;
		private final String hint;
		private final int percent;

		Variation(String label, String hint, int percent) {
			this.label = label;
			this.hint = hint;
			this.percent = percent;
		}

		/** Half the width of the band, as a percentage of the typical value. */
		public int percent() {
			return percent;
		}

		@Override
		public String label() {
			return label;
		}

		@Override
		public String hint() {
			return hint;
		}
	}

	/** The shape of the random delays. */
	public enum Spread implements Labeled {
		HUMAN("Human", "Most delays land near the quick end with an occasional slow one, like real reaction times."),
		BELL("Bell", "Delays cluster around the middle of the band."),
		UNIFORM("Flat", "Every delay in the band is equally likely.");

		private final String label;
		private final String hint;

		Spread(String label, String hint) {
			this.label = label;
			this.hint = hint;
		}

		@Override
		public String label() {
			return label;
		}

		@Override
		public String hint() {
			return hint;
		}
	}

	/** How the cursor gets from where it is to a slot. */
	public enum MouseStyle implements Labeled {
		HUMAN("Human", "A curved, accelerating hand movement with small corrections near the slot."),
		LINEAR("Straight", "A straight line at an eased speed."),
		INSTANT("Instant", "The cursor jumps straight onto the slot.");

		private final String label;
		private final String hint;

		MouseStyle(String label, String hint) {
			this.label = label;
			this.hint = hint;
		}

		@Override
		public String label() {
			return label;
		}

		@Override
		public String hint() {
			return hint;
		}
	}

	/** What happens when you move the mouse yourself while the cursor is being driven. */
	public enum UserInput implements Labeled {
		BLEND("Blend", "Your movement nudges the cursor and the path steers back, as if your hand had been bumped."),
		OVERRIDE("Ignore", "The planned path wins. Your own movement is discarded until the slot is reached."),
		YIELD("Yield", "If you clearly take the mouse, the mod lets go and leaves this refill to you.");

		private final String label;
		private final String hint;

		UserInput(String label, String hint) {
			this.label = label;
			this.hint = hint;
		}

		@Override
		public String label() {
			return label;
		}

		@Override
		public String hint() {
			return hint;
		}
	}

	/** Which totem is picked when the inventory holds several. */
	public enum SlotChoice implements Labeled {
		NEAR("Usually nearest", "Mostly the totem closest to the cursor, now and then another one nearby."),
		NEAREST("Nearest", "Always the totem closest to the cursor."),
		FIRST("First", "The first totem in reading order."),
		LAST("Last", "The last totem in reading order."),
		RANDOM("Random", "Any totem.");

		private final String label;
		private final String hint;

		SlotChoice(String label, String hint) {
			this.label = label;
			this.hint = hint;
		}

		@Override
		public String label() {
			return label;
		}

		@Override
		public String hint() {
			return hint;
		}
	}

	/** Where the totem counter sits. */
	public enum HudAnchor implements Labeled {
		HOTBAR_RIGHT("Right of hotbar", "Beside the hotbar, on the right."),
		HOTBAR_LEFT("Left of hotbar", "Beside the hotbar, on the left."),
		TOP_LEFT("Top left", "In the top-left corner."),
		TOP_RIGHT("Top right", "In the top-right corner."),
		BOTTOM_LEFT("Bottom left", "In the bottom-left corner."),
		BOTTOM_RIGHT("Bottom right", "In the bottom-right corner."),
		CROSSHAIR("Under crosshair", "Just below the crosshair.");

		private final String label;
		private final String hint;

		HudAnchor(String label, String hint) {
			this.label = label;
			this.hint = hint;
		}

		@Override
		public String label() {
			return label;
		}

		@Override
		public String hint() {
			return hint;
		}
	}
}
