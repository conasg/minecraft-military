package com.conasg.modernwarfare.mc.grenade;

import com.conasg.modernwarfare.mc.ModernWarfare;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * A flashbang went off near this player: their ears ring and everything else sounds dull.
 *
 * @param strength from 0 to 1
 */
public record RingingPayload(int ticks, float strength) implements CustomPacketPayload {

    public static final Type<RingingPayload> TYPE = new Type<>(ModernWarfare.id("ringing"));
    private static final StreamCodec<RegistryFriendlyByteBuf, RingingPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, RingingPayload::ticks, ByteBufCodecs.FLOAT, RingingPayload::strength, RingingPayload::new);

    public static void register() {
        PayloadTypeRegistry.clientboundPlay().register(TYPE, CODEC);
    }

    @Override
    public Type<RingingPayload> type() {
        return TYPE;
    }
}
