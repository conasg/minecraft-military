package com.conasg.overpressure.mc.network;

import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.spec.BlastSpec;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Registers Overpressure multiplayer packets and provides range-scoped send helpers. */
public final class OverpressureNetwork {

    private OverpressureNetwork() {}

    public static void registerPayloads() {
        PayloadTypeRegistry.clientboundPlay().register(BlastDetonatePayload.TYPE, BlastDetonatePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(BlastTraumaPayload.TYPE, BlastTraumaPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(RadiationStatePayload.TYPE, RadiationStatePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(RadiationDebugPayload.TYPE, RadiationDebugPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(GasVolumePayload.TYPE, GasVolumePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(FuelMistPayload.TYPE, FuelMistPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ChangedLandPayload.TYPE, ChangedLandPayload.CODEC);
    }

    /** Sends one compact detonation packet to every player in {@code level} who could see the cloud. */
    public static void broadcastDetonation(ServerLevel level, int blastId, BlastSpec spec, int dustColorRgb, byte visualFlags) {
        double maxDist = Math.max(BlastPhysics.sightRangeBlocks(spec), BlastPhysics.empRadiusBlocks(spec));
        double maxDistSq = maxDist * maxDist;
        BlastDetonatePayload payload = BlastDetonatePayload.fromSpec(blastId, spec, dustColorRgb, visualFlags);

        for (ServerPlayer player : level.players()) {
            if (RemoteViews.distanceSq(player, spec.origin().x(), spec.origin().y(), spec.origin().z()) <= maxDistSq
                    && player.connection != null
                    && ServerPlayNetworking.canSend(player, BlastDetonatePayload.TYPE)) {
                ServerPlayNetworking.send(player, payload);
            }
        }
    }

    /** Tells everybody who could hear it that a thermobaric warhead has started releasing its mist. */
    public static void broadcastFuelMist(ServerLevel level, BlastSpec spec) {
        double range = BlastPhysics.characteristicRadii(spec).visualRange();
        FuelMistPayload payload = new FuelMistPayload(
                spec.origin().x(), spec.origin().y(), spec.origin().z(), spec.energyMJ(), spec.seed());
        for (ServerPlayer player : level.players()) {
            if (RemoteViews.distanceSq(player, payload.x(), payload.y(), payload.z()) <= range * range
                    && player.connection != null
                    && ServerPlayNetworking.canSend(player, FuelMistPayload.TYPE)) {
                ServerPlayNetworking.send(player, payload);
            }
        }
    }

    public static void broadcastGasVolume(ServerLevel level, Vec3 origin, GasVolumePayload payload) {
        double maxDistSq = GasVolumePayload.SEEN_FROM * GasVolumePayload.SEEN_FROM;
        for (ServerPlayer player : level.players()) {
            if ((payload.remove() || RemoteViews.distanceSq(player, origin.x(), origin.y(), origin.z()) <= maxDistSq)
                    && player.connection != null
                    && ServerPlayNetworking.canSend(player, GasVolumePayload.TYPE)) {
                ServerPlayNetworking.send(player, payload);
            }
        }
    }

    public static void sendTrauma(ServerPlayer player, BlastTraumaPayload payload) {
        if (player.connection != null && ServerPlayNetworking.canSend(player, BlastTraumaPayload.TYPE)) {
            ServerPlayNetworking.send(player, payload);
        }
    }

    public static void sendRadiationState(ServerPlayer player, RadiationStatePayload payload) {
        if (player.connection != null && ServerPlayNetworking.canSend(player, RadiationStatePayload.TYPE)) {
            ServerPlayNetworking.send(player, payload);
        }
    }

    public static void sendRadiationDebug(ServerPlayer player, RadiationDebugPayload payload) {
        if (player.connection != null && ServerPlayNetworking.canSend(player, RadiationDebugPayload.TYPE)) {
            ServerPlayNetworking.send(player, payload);
        }
    }
}
