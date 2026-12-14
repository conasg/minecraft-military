package com.conasg.modernwarfare.mc.network;

import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Client → server: operator's normalized cursor position while focused on a tactical monitor. */
public record MonitorCursorPayload(
        BlockPos pos,
        float nx,
        float ny,
        boolean active
) implements CustomPacketPayload {

    public static final Type<MonitorCursorPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ModernWarfare.MOD_ID, "monitor_cursor"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MonitorCursorPayload> CODEC =
            StreamCodec.composite(
                    BlockPos.STREAM_CODEC, MonitorCursorPayload::pos,
                    ByteBufCodecs.FLOAT, MonitorCursorPayload::nx,
                    ByteBufCodecs.FLOAT, MonitorCursorPayload::ny,
                    ByteBufCodecs.BOOL, MonitorCursorPayload::active,
                    MonitorCursorPayload::new);

    @Override
    public Type<MonitorCursorPayload> type() {
        return TYPE;
    }
}
