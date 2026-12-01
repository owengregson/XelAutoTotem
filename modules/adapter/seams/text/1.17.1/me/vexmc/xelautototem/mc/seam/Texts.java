package me.vexmc.xelautototem.mc.seam;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextComponent;

/** Seam: plain text as a chat component. Until 1.19 that was its own class. */
public final class Texts {
	private Texts() {
	}

	public static Component literal(String text) {
		return new TextComponent(text);
	}
}
