package me.vexmc.xelautototem.mc;

import me.vexmc.xelautototem.kernel.XatCore;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;

/**
 * Where the mixins land. They stay one-liners that call in here, so nothing
 * about the mod's behaviour lives inside injected code.
 */
public final class Hooks {
	/** A capture lapses this long after it was last asked for. */
	private static final long CAPTURE_LEASE_NANOS = 750_000_000L;

	private static XatCore core;
	private static long captureUntil;
	private static boolean feeding;

	private Hooks() {
	}

	static void install(XatCore instance) {
		core = instance;
	}

	/** The running kernel, or null if the adapter has not started. */
	static XatCore core() {
		return core;
	}

	/** Start of a frame, before the game processes it. */
	public static void frame() {
		if (core != null) {
			core.onFrame();
		}
	}

	// ---- shutting the player's mouse out ---------------------------------------------

	/**
	 * Starts, renews or ends the capture. It is a lease, not a switch: the
	 * engine renews it every frame it is moving the cursor, and if the renewals
	 * stop for any reason the player has their mouse back within a second.
	 */
	static void captureMouse(boolean capture) {
		captureUntil = capture ? System.nanoTime() + CAPTURE_LEASE_NANOS : 0;
	}

	/** Marks the cursor moves the mod itself delivers, so they are not blocked. */
	static void feeding(boolean on) {
		feeding = on;
	}

	/**
	 * Whether a mouse event that is arriving from the windowing library should
	 * be dropped. True only while a capture is live, a screen is open, and the
	 * event is not one of ours. With no screen the mouse steers the camera, and
	 * that is never taken away.
	 */
	public static boolean blocksMouse() {
		if (feeding || captureUntil == 0) {
			return false;
		}
		if (System.nanoTime() > captureUntil) {
			captureUntil = 0;
			return false;
		}
		return me.vexmc.xelautototem.mc.seam.Screens.current(Minecraft.getInstance()) != null;
	}

	// ---- totem pops -------------------------------------------------------------------

	private static final byte TOTEM_USED = 35;

	/**
	 * An entity status packet reached its handler. Only the local player's own
	 * totem pop is of interest.
	 *
	 * The handler runs twice for every packet: first on the network thread,
	 * where it does nothing but reschedule itself, then on the client thread.
	 * Only the second call counts.
	 */
	public static void entityEvent(ClientboundEntityEventPacket packet) {
		Minecraft mc = Minecraft.getInstance();
		if (core == null || packet.getEventId() != TOTEM_USED || !mc.isSameThread() || mc.level == null) {
			return;
		}
		if (packet.getEntity(mc.level) == mc.player) {
			core.onPop();
		}
	}
}
