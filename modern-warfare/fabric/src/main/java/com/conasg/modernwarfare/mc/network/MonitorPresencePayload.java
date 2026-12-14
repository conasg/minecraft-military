package com.conasg.modernwarfare.mc.network;

import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Server → nearby clients: shows the active operator's live cursor on the in-world monitor wall. */
public record MonitorPresencePayload(
        BlockPos pos,
        float nx,
        float ny,
        boolean active,
        String operatorName
) implements CustomPacketPayload {

    public static final Type<MonitorPresencePayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ModernWarfare.MOD_ID, "monitor_presence"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MonitorPresencePayload> CODEC =
            StreamCodec.composite(
                    BlockPos.STREAM_CODEC, MonitorPresencePayload::pos,
                    ByteBufCodecs.FLOAT, MonitorPresencePayload::nx,
                    ByteBufCodecs.FLOAT, MonitorPresencePayload::ny,
                    ByteBufCodecs.BOOL, MonitorPresencePayload::active,
                    ByteBufCodecs.STRING_UTF8, MonitorPresencePayload::operatorName,
                    MonitorPresencePayload::new);

    @Override
    public Type<MonitorPresencePayload> type() {
        return TYPE;
    }
}
