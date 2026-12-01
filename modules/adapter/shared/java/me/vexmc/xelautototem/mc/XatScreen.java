package me.vexmc.xelautototem.mc;

import com.mojang.blaze3d.platform.InputConstants;

import me.vexmc.xelautototem.kernel.XatCore;
import me.vexmc.xelautototem.kernel.port.Canvas;
import me.vexmc.xelautototem.kernel.ui.ConfigUi;
import me.vexmc.xelautototem.kernel.ui.UiInput;
import me.vexmc.xelautototem.mc.seam.ScreenInputBase;
import me.vexmc.xelautototem.mc.seam.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * The game-side half of the settings screen: an empty screen that hands its
 * drawing surface and its input to the kernel's {@link ConfigUi}.
 *
 * The two base classes it sits on, {@code ScreenRenderBase} and
 * {@code ScreenInputBase}, are seams. They absorb the three different ways
 * Minecraft has drawn screens and the three ways it has delivered input since
 * 1.17, and turn them into the three callbacks below.
 */
public final class XatScreen extends ScreenInputBase {
	private final Screen parent;
	private final ConfigUi ui;
	private final UiInput input = new UiInput();
	private boolean closing;

	public XatScreen(Screen parent, XatCore core) {
		super("XelAutoTotem");
		this.parent = parent;
		this.ui = core.openConfig();
	}

	/** The kernel screen behind this one. */
	public ConfigUi ui() {
		return ui;
	}

	@Override
	protected void paint(Canvas canvas, int mouseX, int mouseY) {
		// A click counts where it happened. If one is waiting to be handled, this
		// frame keeps the position the click came with, even if the pointer has
		// moved on since.
		if (!input.pressed && !input.rightPressed) {
			input.mouseX = mouseX;
			input.mouseY = mouseY;
		}
		ui.render(canvas, input, System.nanoTime() / 1_000_000.0);
	}

	@Override
	protected void pointer(double x, double y, int button, boolean down) {
		input.mouseX = (int) x;
		input.mouseY = (int) y;
		// The game's own constants, never raw numbers. Left and right were 0 and
		// 1 until 26.3, which moved to SDL and made them 1 and 3.
		if (button == InputConstants.MOUSE_BUTTON_LEFT) {
			input.down = down;
			if (down) {
				input.pressed = true;
			} else {
				input.released = true;
			}
		} else if (button == InputConstants.MOUSE_BUTTON_RIGHT && down) {
			input.rightPressed = true;
		}
	}

	@Override
	protected void wheel(double amount) {
		input.scroll += amount;
	}

	@Override
	protected boolean key(int keyCode) {
		// The game's own constants, not raw numbers: the key library changed in 26.3.
		if (keyCode == InputConstants.KEY_ESCAPE) {
			// Escape first backs out of whatever the screen is in the middle of,
			// such as typing a number. Only with nothing pending does it close.
			if (!input.capturesKeys) {
				return false;
			}
			input.key = UiInput.KEY_ESCAPE;
			return true;
		}
		int digit = digit(keyCode);
		if (digit >= 0) {
			input.digits += (char) ('0' + digit);
			return true;
		}
		int key = keyCode == InputConstants.KEY_LEFT ? UiInput.KEY_LEFT
				: keyCode == InputConstants.KEY_RIGHT ? UiInput.KEY_RIGHT
				: keyCode == InputConstants.KEY_UP ? UiInput.KEY_UP
				: keyCode == InputConstants.KEY_DOWN ? UiInput.KEY_DOWN
				: keyCode == InputConstants.KEY_BACKSPACE ? UiInput.KEY_BACKSPACE
				: keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER ? UiInput.KEY_ENTER
				: UiInput.KEY_NONE;
		if (key == UiInput.KEY_NONE) {
			return false;
		}
		input.key = key;
		return true;
	}

	/** The digit a key types, from the top row or the number pad, or -1. */
	private static int digit(int keyCode) {
		// The codes are compared one by one, not as a range: nothing promises
		// that a key library numbers its digit keys in order.
		int[] row = {InputConstants.KEY_0, InputConstants.KEY_1, InputConstants.KEY_2, InputConstants.KEY_3,
				InputConstants.KEY_4, InputConstants.KEY_5, InputConstants.KEY_6, InputConstants.KEY_7,
				InputConstants.KEY_8, InputConstants.KEY_9};
		int[] pad = {InputConstants.KEY_NUMPAD0, InputConstants.KEY_NUMPAD1, InputConstants.KEY_NUMPAD2,
				InputConstants.KEY_NUMPAD3, InputConstants.KEY_NUMPAD4, InputConstants.KEY_NUMPAD5,
				InputConstants.KEY_NUMPAD6, InputConstants.KEY_NUMPAD7, InputConstants.KEY_NUMPAD8,
				InputConstants.KEY_NUMPAD9};
		for (int i = 0; i < 10; i++) {
			if (keyCode == row[i] || keyCode == pad[i]) {
				return i;
			}
		}
		return -1;
	}

	@Override
	public void tick() {
		// "Done" is noticed while drawing; the screen is swapped out here, on a
		// tick, never from inside the render pass.
		if (ui.closeRequested() && !closing) {
			onClose();
		}
	}

	@Override
	public void onClose() {
		closing = true;
		Screens.show(Minecraft.getInstance(), parent);
	}

	@Override
	public void removed() {
		ui.closed();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
