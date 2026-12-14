package com.conasg.modernengineering.mc.network;

import com.conasg.modernengineering.mc.CableSnapshot;
import com.conasg.modernengineering.mc.ModernEngineering;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** S2C: Adds or updates a single cable (on placement, active falling ticks, and settle). */
public record CableUpsertPayload(CableSnapshot cable) implements CustomPacketPayload {

    public static final Type<CableUpsertPayload> TYPE = new Type<>(ModernEngineering.id("cable_upsert"));

    public static final StreamCodec<ByteBuf, CableUpsertPayload> CODEC =
            CableSnapshot.STREAM_CODEC.map(CableUpsertPayload::new, CableUpsertPayload::cable);

    @Override
    public Type<CableUpsertPayload> type() {
        return TYPE;
    }
}
