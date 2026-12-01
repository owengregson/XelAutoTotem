package me.vexmc.xelautototem.mc.seam;

import net.minecraft.client.player.LocalPlayer;

/** Seam: client-side messages. Up to 1.21.11 one method with a flag for the action bar. */
public final class Messages {
	private Messages() {
	}

	public static void actionBar(LocalPlayer player, String text) {
		player.displayClientMessage(Texts.literal(text), true);
	}

	public static void chat(LocalPlayer player, String text) {
		player.displayClientMessage(Texts.literal(text), false);
	}
}
