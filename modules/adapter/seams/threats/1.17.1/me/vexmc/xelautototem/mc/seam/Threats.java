package me.vexmc.xelautototem.mc.seam;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.MinecartTNT;

/** Seam: the one dangerous entity whose class moved. */
public final class Threats {
	private Threats() {
	}

	public static boolean isTntMinecart(Entity entity) {
		return entity instanceof MinecartTNT;
	}
}
