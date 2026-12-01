package me.vexmc.xelautototem.mc.seam;

import net.minecraft.network.chat.Component;

/** Seam: plain text as a chat component. From 1.19 a factory on Component. */
public final class Texts {
	private Texts() {
	}

	public static Component literal(String text) {
		return Component.literal(text);
	}
}
