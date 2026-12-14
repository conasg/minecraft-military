package com.conasg.modernengineering.mc.network;

import com.conasg.modernengineering.mc.ModernEngineering;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** S2C: Opens full-screen interactive Focus Mode for a multi-block Data or Power Wall Monitor. */
public record OpenFocusMonitorPayload(BlockPos masterPos) implements CustomPacketPayload {

    public static final Type<OpenFocusMonitorPayload> TYPE = new Type<>(ModernEngineering.id("open_focus_monitor"));

    public static final StreamCodec<ByteBuf, OpenFocusMonitorPayload> CODEC =
            BlockPos.STREAM_CODEC.map(OpenFocusMonitorPayload::new, OpenFocusMonitorPayload::masterPos);

    @Override
    public Type<OpenFocusMonitorPayload> type() {
        return TYPE;
    }
}
