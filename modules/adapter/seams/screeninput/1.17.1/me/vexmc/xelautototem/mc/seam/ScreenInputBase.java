package me.vexmc.xelautototem.mc.seam;

/**
 * Seam: the input half of the settings screen.
 *
 * Up to 1.20.1 input arrives as loose numbers and the wheel has one axis.
 */
public abstract class ScreenInputBase extends ScreenRenderBase {
	protected ScreenInputBase(String title) {
		super(title);
	}

	/** A mouse button went down or up at a GUI-scaled position. */
	protected abstract void pointer(double x, double y, int button, boolean down);

	/** The wheel moved. Positive is up. */
	protected abstract void wheel(double amount);

	/** A key went down. Returns true when the screen used it. */
	protected abstract boolean key(int keyCode);

	@Override
	public boolean mouseClicked(double x, double y, int button) {
		pointer(x, y, button, true);
		return true;
	}

	@Override
	public boolean mouseReleased(double x, double y, int button) {
		pointer(x, y, button, false);
		return true;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double amount) {
		wheel(amount);
		return true;
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		return key(keyCode) || super.keyPressed(keyCode, scanCode, modifiers);
	}
}
