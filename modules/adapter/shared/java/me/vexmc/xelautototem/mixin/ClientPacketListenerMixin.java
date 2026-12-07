package me.vexmc.xelautototem.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import me.vexmc.xelautototem.mc.Hooks;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;

/**
 * Hears a totem pop the moment the server reports it.
 *
 * Entity status 35 is "totem of undying used". The client deals with it right
 * here in the packet handler (particles, sound, the floating totem) and never
 * passes it on to the entity, so this is the one place to listen. The status
 * arrives before the emptied off hand does, which lets the engine start its
 * reaction time at the pop itself.
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
	@Inject(method = "handleEntityEvent", at = @At("HEAD"))
	private void xelautototem$entityEvent(ClientboundEntityEventPacket packet, CallbackInfo ci) {
		Hooks.entityEvent(packet);
	}
}
