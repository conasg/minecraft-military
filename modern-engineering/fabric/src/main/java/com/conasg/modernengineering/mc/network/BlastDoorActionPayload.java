package com.conasg.modernengineering.mc.network;

import com.conasg.modernengineering.mc.ModernEngineering;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** C2S: Submits a PIN unlock, PIN set, or PIN clear action to a Blast Door master controller. */
public record BlastDoorActionPayload(
        BlockPos masterPos,
        int action,
        String pin
) implements CustomPacketPayload {

    public static final int ACTION_UNLOCK = 0;
    public static final int ACTION_SET_PIN = 1;
    public static final int ACTION_CLEAR_PIN = 2;

    public static final Type<BlastDoorActionPayload> TYPE = new Type<>(ModernEngineering.id("blast_door_action"));

    public static final StreamCodec<ByteBuf, BlastDoorActionPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, BlastDoorActionPayload::masterPos,
            ByteBufCodecs.VAR_INT, BlastDoorActionPayload::action,
            ByteBufCodecs.stringUtf8(16), BlastDoorActionPayload::pin,
            BlastDoorActionPayload::new
    );

    @Override
    public Type<BlastDoorActionPayload> type() {
        return TYPE;
    }
}
