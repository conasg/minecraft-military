package com.conasg.modernengineering.mc.network;

import com.conasg.modernengineering.mc.ModernEngineering;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** C2S: Updates label and/or writes a new one-way hashed encryption key to a Wireless Transceiver. */
public record ConfigureTransceiverPayload(
        BlockPos pos,
        String label,
        String newRawKey,
        boolean updateKey
) implements CustomPacketPayload {

    public static final Type<ConfigureTransceiverPayload> TYPE = new Type<>(ModernEngineering.id("config_transceiver"));

    public static final StreamCodec<ByteBuf, ConfigureTransceiverPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ConfigureTransceiverPayload::pos,
            ByteBufCodecs.stringUtf8(32), ConfigureTransceiverPayload::label,
            ByteBufCodecs.stringUtf8(48), ConfigureTransceiverPayload::newRawKey,
            ByteBufCodecs.BOOL, ConfigureTransceiverPayload::updateKey,
            ConfigureTransceiverPayload::new
    );

    @Override
    public Type<ConfigureTransceiverPayload> type() {
        return TYPE;
    }
}
