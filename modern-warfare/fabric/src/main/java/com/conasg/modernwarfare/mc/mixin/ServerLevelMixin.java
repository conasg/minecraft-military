package com.conasg.modernwarfare.mc.mixin;

import com.conasg.modernwarfare.mc.cctv.FeedSessions;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Sends particles on a player's camera feed to that player. */
@Mixin(ServerLevel.class)
public abstract class ServerLevelMixin {

    @Inject(method = "sendParticles(Lnet/minecraft/server/level/ServerPlayer;ZDDDLnet/minecraft/network/protocol/Packet;)Z",
            at = @At("HEAD"), cancellable = true)
    private void modernWarfare$sendFeedParticles(ServerPlayer player, boolean overrideLimiter, double x, double y,
                                                 double z, Packet<?> packet, CallbackInfoReturnable<Boolean> cir) {
        if (player.level() == (Object) this && FeedSessions.watches(player, x, z)) {
            player.connection.send(packet);
            cir.setReturnValue(true);
        }
    }
}
