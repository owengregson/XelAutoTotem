package me.vexmc.xelautototem.kernel.engine;

/** Counters for the current session. */
public final class EngineStats {
	int pops;
	private int refills;
	private double lastRefillMillis = -1;
	private double totalRefillMillis;

	void recordRefill(double millis) {
		refills++;
		lastRefillMillis = millis;
		totalRefillMillis += millis;
	}

	/** Totems popped since the game started. */
	public int pops() {
		return pops;
	}

	/** Refills the mod completed. */
	public int refills() {
		return refills;
	}

	/** Time from needing a totem to having one, for the latest refill, or -1 before the first. */
	public double lastRefillMillis() {
		return lastRefillMillis;
	}

	public double averageRefillMillis() {
		return refills == 0 ? -1 : totalRefillMillis / refills;
	}
}
