package me.vexmc.xelautototem.kernel.ui;

/**
 * What the player did with mouse and keyboard since the last frame.
 *
 * The adapter's screen collects events as the game delivers them and hands
 * the kernel one of these per frame. The kernel's interface is drawn and
 * handled in the same pass, so there is no widget tree to keep in sync.
 */
public final class UiInput {
	/** The kernel's own key vocabulary. Adapters translate from whatever the game uses. */
	public static final int KEY_NONE = 0;
	public static final int KEY_LEFT = 1;
	public static final int KEY_RIGHT = 2;
	public static final int KEY_UP = 3;
	public static final int KEY_DOWN = 4;
	public static final int KEY_ENTER = 5;
	public static final int KEY_ESCAPE = 6;
	public static final int KEY_BACKSPACE = 7;

	/** Mouse position in GUI-scaled pixels. */
	public int mouseX;
	public int mouseY;
	/** The left button went down since the last frame. */
	public boolean pressed;
	/** The left button came up since the last frame. */
	public boolean released;
	/** The left button is being held. */
	public boolean down;
	/** The right button went down since the last frame. */
	public boolean rightPressed;
	/** Wheel movement since the last frame. Positive scrolls up. */
	public double scroll;
	/** One key pressed since the last frame, or {@link #KEY_NONE}. */
	public int key = KEY_NONE;
	/** Digits typed since the last frame, in order. Empty when there were none. */
	public String digits = "";

	/**
	 * True while the screen is in the middle of something a key would finish or
	 * cancel, such as typing a number. The adapter asks before letting Escape
	 * close the screen.
	 */
	public boolean capturesKeys;

	/** Clears the per-frame parts once a frame has consumed them. Position and held state stay. */
	public void endFrame() {
		pressed = false;
		released = false;
		rightPressed = false;
		scroll = 0;
		key = KEY_NONE;
		digits = "";
	}

	boolean over(int x, int y, int width, int height) {
		return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
	}
}
