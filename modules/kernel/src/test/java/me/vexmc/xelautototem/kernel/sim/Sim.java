package me.vexmc.xelautototem.kernel.sim;

import java.util.function.BooleanSupplier;

import me.vexmc.xelautototem.kernel.config.Settings;
import me.vexmc.xelautototem.kernel.engine.TotemEngine;
import me.vexmc.xelautototem.kernel.util.Rng;

/**
 * Drives a {@link TotemEngine} against a {@link FakeGame} the way the client
 * drives the mod: a frame hook every frame, a tick every 50 ms, and a draw at
 * the end of each frame.
 */
public final class Sim {
	public final FakeGame game = new FakeGame();
	public Settings settings = Settings.defaults();
	public final TotemEngine engine;

	private final long frameNanos;
	private long sinceTick;
	private long elapsed;

	public Sim(long seed) {
		this(seed, 144);
	}

	public Sim(long seed, int fps) {
		this.engine = new TotemEngine(game, () -> settings, new Rng(seed));
		this.frameNanos = 1_000_000_000L / fps;
	}

	/** Runs for the given simulated time. */
	public void run(double millis) {
		runUntil(() -> false, millis);
	}

	/**
	 * Runs until the condition holds or the time is up.
	 *
	 * @return simulated milliseconds that passed
	 */
	public double runUntil(BooleanSupplier condition, double timeoutMillis) {
		long start = elapsed;
		long limit = (long) (timeoutMillis * 1_000_000);
		while (elapsed - start < limit) {
			frame();
			if (condition.getAsBoolean()) {
				break;
			}
		}
		return (elapsed - start) / 1_000_000.0;
	}

	private void frame() {
		game.advance(frameNanos);
		elapsed += frameNanos;
		sinceTick += frameNanos;
		engine.onFrame();
		while (sinceTick >= 50_000_000L) {
			sinceTick -= 50_000_000L;
			if (!game.paused) {
				game.tick();
				engine.onTick();
			}
		}
		game.render();
	}

	public double millis() {
		return elapsed / 1_000_000.0;
	}
}
