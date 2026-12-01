package me.vexmc.xelautototem.mc.selftest;

import net.minecraft.server.MinecraftServer;

/** Self-test seam: running a command as the server console. 1.19 split parsing from running; this is the one that takes a string. */
public final class TestCommands {
	private TestCommands() {
	}

	/** Must be called on the server thread. */
	public static void run(MinecraftServer server, String command) {
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
	}
}
