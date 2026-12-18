package com.conasg.modernengineering.mc.network;

import com.conasg.modernengineering.mc.ModernEngineering;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C2S: Interactive command sent from {@code EngineeringMonitorFocusScreen} to a multi-block wall monitor
 * master (toggle display mode, toggle a device's Data connection ON/OFF, delete a missing device,
 * clear all lost devices, or update VLAN/Network Key).
 */
public record MonitorActionPayload(
        BlockPos masterPos,
        int action,
        BlockPos targetPos,
        String textA,
        String textB
) implements CustomPacketPayload {

    public static final int ACTION_SET_MODE = 1;        // textA = "0" or "1"
    public static final int ACTION_TOGGLE_DEVICE = 2;   // targetPos = device BlockPos
    public static final int ACTION_DELETE_LOST = 3;     // targetPos = lost device BlockPos
    public static final int ACTION_CLEAR_ALL_LOST = 4;
    public static final int ACTION_SET_VLAN = 5;        // textA = vlan, textB = optional key (or keep)

    public static final Type<MonitorActionPayload> TYPE = new Type<>(ModernEngineering.id("monitor_action"));

    public static final StreamCodec<ByteBuf, MonitorActionPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, MonitorActionPayload::masterPos,
            ByteBufCodecs.VAR_INT, MonitorActionPayload::action,
            BlockPos.STREAM_CODEC, MonitorActionPayload::targetPos,
            ByteBufCodecs.stringUtf8(48), MonitorActionPayload::textA,
            ByteBufCodecs.stringUtf8(48), MonitorActionPayload::textB,
            MonitorActionPayload::new
    );

    @Override
    public Type<MonitorActionPayload> type() {
        return TYPE;
    }
}
