package com.jamino.nimblerewynnded.mixin;

import com.jamino.nimblerewynnded.perspective.FreeThirdPersonPerspective;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(ClientCommonPacketListenerImpl.class)
public class ClientCommonPacketListenerMixin {
    /**
     * In free third person, clicks sent without the attack/use keys (e.g. Wynntils spell macros)
     * turn the player towards the crosshair before they reach the server.
     */
    @ModifyVariable(method = "send(Lnet/minecraft/network/protocol/Packet;)V", at = @At("HEAD"), argsOnly = true)
    private Packet<?> nimble$aimClickPackets(Packet<?> packet) {
        if ((Object) this instanceof ClientPacketListener) {
            return FreeThirdPersonPerspective.beforePacketSent(packet);
        }
        return packet;
    }
}
