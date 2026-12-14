package com.conasg.modernengineering.mc.network;

import com.conasg.modernengineering.mc.ModernEngineering;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/** S2C: Removes a cable by UUID from client state. */
public record CableRemovePayload(UUID cableId) implements CustomPacketPayload {

    public static final Type<CableRemovePayload> TYPE = new Type<>(ModernEngineering.id("cable_remove"));

    public static final StreamCodec<ByteBuf, CableRemovePayload> CODEC =
            UUIDUtil.STREAM_CODEC.map(CableRemovePayload::new, CableRemovePayload::cableId);

    @Override
    public Type<CableRemovePayload> type() {
        return TYPE;
    }
}
