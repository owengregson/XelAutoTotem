package me.vexmc.xelautototem.mc.seam;

import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

/**
 * Seam: the input half of the settings screen.
 *
 * 1.21.9 wrapped mouse and key input in event records.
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
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		pointer(event.x(), event.y(), event.button(), true);
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		pointer(event.x(), event.y(), event.button(), false);
		return true;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
		wheel(vertical);
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		return key(event.key()) || super.keyPressed(event);
	}
}
