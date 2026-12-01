package me.vexmc.xelautototem.mc.selftest;

import net.minecraft.server.MinecraftServer;

/** Self-test seam: running a command as the server console. Up to 1.18.2. */
public final class TestCommands {
	private TestCommands() {
	}

	/** Must be called on the server thread. */
	public static void run(MinecraftServer server, String command) {
		server.getCommands().performCommand(server.createCommandSourceStack(), command);
	}
}
