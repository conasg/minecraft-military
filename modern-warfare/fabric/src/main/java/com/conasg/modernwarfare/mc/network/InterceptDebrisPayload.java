package com.conasg.modernwarfare.mc.network;

import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.overpressure.mc.network.RemoteViews;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * A missile was blown apart in the air: show burning wreckage and a dirty smoke puff.
 *
 * @param velocity how fast the wreck was going, in blocks per second
 * @param size     1 for a cruise missile
 */
public record InterceptDebrisPayload(Vec3 pos, Vec3 velocity, float size) implements CustomPacketPayload {

    private static final double RANGE = 480.0;

    public static final Type<InterceptDebrisPayload> TYPE = new Type<>(ModernWarfare.id("intercept_debris"));
    public static final StreamCodec<RegistryFriendlyByteBuf, InterceptDebrisPayload> CODEC = StreamCodec.composite(
            Vec3.STREAM_CODEC, InterceptDebrisPayload::pos,
            Vec3.STREAM_CODEC, InterceptDebrisPayload::velocity,
            ByteBufCodecs.FLOAT, InterceptDebrisPayload::size,
            InterceptDebrisPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void send(ServerLevel level, Vec3 pos, Vec3 velocity, float size) {
        InterceptDebrisPayload payload = new InterceptDebrisPayload(pos, velocity, size);
        com.conasg.modernwarfare.mc.flight.FarSparks.add(level, com.conasg.modernwarfare.core.sensing.FarSpark.HIT, pos, velocity.scale(0.3), RANGE);
        for (ServerPlayer player : level.players()) {
            if (RemoteViews.distanceSq(player, pos.x, pos.y, pos.z) <= RANGE * RANGE
                    && ServerPlayNetworking.canSend(player, TYPE)) {
                ServerPlayNetworking.send(player, payload);
            }
        }
    }
}
