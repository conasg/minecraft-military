package com.conasg.modernengineering.mc.network;

import com.conasg.modernengineering.mc.ModernEngineering;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/**
 * C2S: Player requests cutting a cable mid-span (or retrieving/removing the entire piece when
 * {@code removeWhole} is true).
 */
public record CableCutPayload(UUID cableId, int segmentIndex, boolean removeWhole) implements CustomPacketPayload {

    public static final Type<CableCutPayload> TYPE = new Type<>(ModernEngineering.id("cable_cut"));

    public static final StreamCodec<ByteBuf, CableCutPayload> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, CableCutPayload::cableId,
            ByteBufCodecs.VAR_INT, CableCutPayload::segmentIndex,
            ByteBufCodecs.BOOL, CableCutPayload::removeWhole,
            CableCutPayload::new
    );

    @Override
    public Type<CableCutPayload> type() {
        return TYPE;
    }
}
