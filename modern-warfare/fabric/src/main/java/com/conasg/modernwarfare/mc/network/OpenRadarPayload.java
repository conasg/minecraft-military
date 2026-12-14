package com.conasg.modernwarfare.mc.network;

import com.conasg.modernwarfare.mc.ModernWarfare;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Server → client: open the radar scope for the radar at {@code pos} (its blips arrive via BE sync). */
public record OpenRadarPayload(BlockPos pos) implements CustomPacketPayload {

    public static final Type<OpenRadarPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ModernWarfare.MOD_ID, "open_radar"));

    public static final StreamCodec<RegistryFriendlyByteBuf, OpenRadarPayload> CODEC =
            StreamCodec.composite(BlockPos.STREAM_CODEC, OpenRadarPayload::pos, OpenRadarPayload::new);

    @Override
    public Type<OpenRadarPayload> type() {
        return TYPE;
    }
}
