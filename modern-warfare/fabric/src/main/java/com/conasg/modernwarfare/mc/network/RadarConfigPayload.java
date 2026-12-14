package com.conasg.modernwarfare.mc.network;

import com.conasg.modernwarfare.mc.ModernWarfare;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Client → server: set the radar at {@code pos} to {@code active} with the given target-category mask. */
public record RadarConfigPayload(BlockPos pos, boolean active, int categoryMask) implements CustomPacketPayload {

    public static final Type<RadarConfigPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ModernWarfare.MOD_ID, "radar_config"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RadarConfigPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, RadarConfigPayload::pos,
            ByteBufCodecs.BOOL, RadarConfigPayload::active,
            ByteBufCodecs.VAR_INT, RadarConfigPayload::categoryMask,
            RadarConfigPayload::new);

    @Override
    public Type<RadarConfigPayload> type() {
        return TYPE;
    }
}
