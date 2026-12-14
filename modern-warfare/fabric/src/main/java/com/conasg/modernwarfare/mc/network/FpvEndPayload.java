package com.conasg.modernwarfare.mc.network;

import com.conasg.modernwarfare.mc.ModernWarfare;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Server → client: the FPV session is over — restore the camera and localize its reason key. */
public record FpvEndPayload(String reasonKey) implements CustomPacketPayload {

    public static final Type<FpvEndPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ModernWarfare.MOD_ID, "fpv_end"));

    public static final StreamCodec<RegistryFriendlyByteBuf, FpvEndPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.STRING_UTF8, FpvEndPayload::reasonKey, FpvEndPayload::new);

    @Override
    public Type<FpvEndPayload> type() {
        return TYPE;
    }
}
