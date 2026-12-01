package me.vexmc.xelautototem.kernel.config;

/** The tabs of the settings screen, which are also the top-level objects of the settings file. */
public enum Section {
	GENERAL("general", "General", "What the mod does and how it gets a totem into your off hand."),
	TRIGGERS("triggers", "Triggers", "When a totem is wanted, and what happens to the item it replaces."),
	TIMING("timing", "Timing", "One typical delay per step, with a little spread around it."),
	MOUSE("mouse", "Mouse", "How the cursor travels to a slot when the inventory is used."),
	HOTBAR("hotbar", "Hotbar", "Keeping spare totems on the hotbar, where they are quickest to reach."),
	HUD("hud", "Display", "The on-screen totem counter and other feedback."),
	ADVANCED("advanced", "Advanced", "Recovery and housekeeping. The defaults suit almost everyone.");

	private final String id;
	private final String title;
	private final String blurb;

	Section(String id, String title, String blurb) {
		this.id = id;
		this.title = title;
		this.blurb = blurb;
	}

	public String id() {
		return id;
	}

	public String title() {
		return title;
	}

	public String blurb() {
		return blurb;
	}
}
