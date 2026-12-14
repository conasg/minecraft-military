package com.conasg.modernengineering.mc.network;

import com.conasg.modernengineering.mc.CableSnapshot;
import com.conasg.modernengineering.mc.ModernEngineering;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

/** S2C: Full cable snapshot sync sent when a player joins or changes dimensions. */
public record CableSyncPayload(List<CableSnapshot> cables) implements CustomPacketPayload {

    public static final Type<CableSyncPayload> TYPE = new Type<>(ModernEngineering.id("cable_sync"));

    public static final StreamCodec<ByteBuf, CableSyncPayload> CODEC =
            CableSnapshot.STREAM_CODEC.apply(ByteBufCodecs.list())
                    .map(CableSyncPayload::new, CableSyncPayload::cables);

    @Override
    public Type<CableSyncPayload> type() {
        return TYPE;
    }
}
