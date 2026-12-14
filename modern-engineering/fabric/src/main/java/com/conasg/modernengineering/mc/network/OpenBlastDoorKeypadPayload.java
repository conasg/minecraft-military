package com.conasg.modernengineering.mc.network;

import com.conasg.modernengineering.mc.ModernEngineering;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** S2C: Opens the phosphor-CRT dual-side Blast Door PIN Keypad screen. */
public record OpenBlastDoorKeypadPayload(
        BlockPos masterPos,
        boolean hasPin,
        boolean open,
        boolean heavy,
        int authorizedSwitches
) implements CustomPacketPayload {

    public static final Type<OpenBlastDoorKeypadPayload> TYPE = new Type<>(ModernEngineering.id("open_blast_door_keypad"));

    public static final StreamCodec<ByteBuf, OpenBlastDoorKeypadPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, OpenBlastDoorKeypadPayload::masterPos,
            ByteBufCodecs.BOOL, OpenBlastDoorKeypadPayload::hasPin,
            ByteBufCodecs.BOOL, OpenBlastDoorKeypadPayload::open,
            ByteBufCodecs.BOOL, OpenBlastDoorKeypadPayload::heavy,
            ByteBufCodecs.VAR_INT, OpenBlastDoorKeypadPayload::authorizedSwitches,
            OpenBlastDoorKeypadPayload::new
    );

    @Override
    public Type<OpenBlastDoorKeypadPayload> type() {
        return TYPE;
    }
}
