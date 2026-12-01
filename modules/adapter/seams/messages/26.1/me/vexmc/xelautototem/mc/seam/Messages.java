package me.vexmc.xelautototem.mc.seam;

import net.minecraft.client.player.LocalPlayer;

/** Seam: client-side messages. 26.1 split the action bar and chat into two methods. */
public final class Messages {
	private Messages() {
	}

	public static void actionBar(LocalPlayer player, String text) {
		player.sendOverlayMessage(Texts.literal(text));
	}

	public static void chat(LocalPlayer player, String text) {
		player.sendSystemMessage(Texts.literal(text));
	}
}
