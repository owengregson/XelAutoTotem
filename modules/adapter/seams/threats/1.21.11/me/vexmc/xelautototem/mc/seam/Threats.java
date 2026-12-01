package me.vexmc.xelautototem.mc.seam;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.minecart.MinecartTNT;

/** Seam: the one dangerous entity whose class moved. 1.21.11 gave minecarts their own package. */
public final class Threats {
	private Threats() {
	}

	public static boolean isTntMinecart(Entity entity) {
		return entity instanceof MinecartTNT;
	}
}
