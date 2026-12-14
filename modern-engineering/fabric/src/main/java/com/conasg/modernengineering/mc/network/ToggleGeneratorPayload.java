package com.conasg.modernengineering.mc.network;

import com.conasg.modernengineering.mc.ModernEngineering;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** C2S: Toggles a Coal Generator's master ON/OFF power switch. */
public record ToggleGeneratorPayload(BlockPos pos) implements CustomPacketPayload {

    public static final Type<ToggleGeneratorPayload> TYPE = new Type<>(ModernEngineering.id("toggle_generator"));

    public static final StreamCodec<ByteBuf, ToggleGeneratorPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ToggleGeneratorPayload::pos,
            ToggleGeneratorPayload::new
    );

    @Override
    public Type<ToggleGeneratorPayload> type() {
        return TYPE;
    }
}
