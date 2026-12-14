package com.conasg.acoustics.mc.network;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

/** Registers Acoustics S2C packets and provides safe send helpers. */
public final class AcousticsNetwork {

    private AcousticsNetwork() {}

    public static void registerPayloads() {
        PayloadTypeRegistry.clientboundPlay().register(AcousticImpulsePayload.TYPE, AcousticImpulsePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(AcousticDebugPayload.TYPE, AcousticDebugPayload.CODEC);
    }

    public static boolean sendImpulse(ServerPlayer player, AcousticImpulsePayload payload) {
        if (player.connection != null && ServerPlayNetworking.canSend(player, AcousticImpulsePayload.TYPE)) {
            ServerPlayNetworking.send(player, payload);
            return true;
        }
        return false;
    }

    public static boolean sendDebug(ServerPlayer player, byte action) {
        if (player.connection != null && ServerPlayNetworking.canSend(player, AcousticDebugPayload.TYPE)) {
            ServerPlayNetworking.send(player, new AcousticDebugPayload(action));
            return true;
        }
        return false;
    }
}
