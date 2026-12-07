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
		frames++;
		if (core != null) {
			core.onFrame();
		}
	}

	// ---- when the frame hook is missing ----------------------------------------------

	/** The game runs at most ten ticks per frame; twice that with no frame means there is no frame hook. */
	private static final int TICKS_WITHOUT_A_FRAME = 20;

	private static int frames;
	private static int framesAtLastTick;
	private static int ticksWithoutFrame;

	/**
	 * Once per client tick, from Fabric API's tick event, which is not one of
	 * this mod's mixins.
	 *
	 * The mixins are allowed to fail without stopping the game, so the frame
	 * hook, the one everything that moves the cursor hangs on, has a stand-in:
	 * if no frame has been seen for a whole second of ticks, each tick counts
	 * as a frame. The cursor then moves twenty times a second, which is coarse
	 * but works.
	 *
	 * @return true on the tick the stand-in takes over, so it can be logged once
	 */
	static boolean tick() {
		if (frames != framesAtLastTick) {
			framesAtLastTick = frames;
			ticksWithoutFrame = 0;
			return false;
		}
		if (ticksWithoutFrame < TICKS_WITHOUT_A_FRAME) {
			return ++ticksWithoutFrame == TICKS_WITHOUT_A_FRAME;
		}
		if (core != null) {
			core.onFrame();
		}
		return false;
	}

	/** How many frames the frame hook has reported. */
	public static int frames() {
		return frames;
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
