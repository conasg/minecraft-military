package com.conasg.modernwarfare.mc.network;

import com.conasg.modernwarfare.mc.ModernWarfare;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Server → client: an FPV session opened — switch the camera to this drone and capture input. */
public record FpvStartPayload(int droneId) implements CustomPacketPayload {

    public static final Type<FpvStartPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ModernWarfare.MOD_ID, "fpv_start"));

    public static final StreamCodec<RegistryFriendlyByteBuf, FpvStartPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, FpvStartPayload::droneId, FpvStartPayload::new);

    @Override
    public Type<FpvStartPayload> type() {
        return TYPE;
    }
}
