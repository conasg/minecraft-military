package com.conasg.modernwarfare.mc.mixin;

import com.conasg.modernwarfare.mc.cctv.FeedSessions;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** Sends "something happened here" packets, such as blocks breaking, to players watching the spot on a feed. */
@Mixin(PlayerList.class)
public abstract class PlayerListMixin {

    @Shadow
    @Final
    private List<ServerPlayer> players;

    @Inject(method = "broadcast", at = @At("TAIL"))
    private void modernWarfare$broadcastToFeeds(@Nullable Player except, double x, double y, double z, double range,
                                                ResourceKey<Level> dimension, Packet<?> packet, CallbackInfo ci) {
        if (packet instanceof ClientboundSoundPacket || packet instanceof ClientboundSoundEntityPacket) {
            return; // Cameras have no microphone.
        }
        for (ServerPlayer player : players) {
            if (player != except && player.level().dimension() == dimension
                    && player.distanceToSqr(x, y, z) >= range * range && FeedSessions.watches(player, x, z)) {
                player.connection.send(packet);
            }
        }
    }
}
