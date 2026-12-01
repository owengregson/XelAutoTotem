package me.vexmc.xelautototem.bootstrap;

/**
 * What every adapter exposes to the bootstrap.
 *
 * The implementation is {@code me.vexmc.xelautototem.mc.McEntry}, compiled once
 * per Minecraft version and relocated to its own package in the shipped jar.
 * Nothing in this interface may mention a Minecraft type: the bootstrap is
 * compiled without the game on its classpath.
 */
public interface AdapterEntry {
	/** Called once from the client entrypoint. Registers every hook the mod uses. */
	void start();

	/**
	 * The object Mod Menu should use as this mod's {@code ModMenuApi}. Only called
	 * when Mod Menu is installed, so the adapter may freely link against it here.
	 */
	Object modMenuApi();
}
