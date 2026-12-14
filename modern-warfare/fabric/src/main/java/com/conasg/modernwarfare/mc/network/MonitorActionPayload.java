package com.conasg.modernwarfare.mc.network;

import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Client → server tactical monitor action: switch app mode, update strike target,
 * launch a missile/OWA salvo, or link an operator directly into a drone's FPV feed.
 */
public record MonitorActionPayload(
        BlockPos pos,
        int action,
        int a,
        int b,
        int c
) implements CustomPacketPayload {

    public static final int ACTION_SET_MODE = 0;
    public static final int ACTION_SET_STRIKE_TARGET = 1;
    public static final int ACTION_LAUNCH_STRIKE = 2;
    public static final int ACTION_CONNECT_FPV = 3;
    public static final int ACTION_RELAY_TARGET = 4;

    public static final Type<MonitorActionPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ModernWarfare.MOD_ID, "monitor_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MonitorActionPayload> CODEC =
            StreamCodec.composite(
                    BlockPos.STREAM_CODEC, MonitorActionPayload::pos,
                    ByteBufCodecs.VAR_INT, MonitorActionPayload::action,
                    ByteBufCodecs.VAR_INT, MonitorActionPayload::a,
                    ByteBufCodecs.VAR_INT, MonitorActionPayload::b,
                    ByteBufCodecs.VAR_INT, MonitorActionPayload::c,
                    MonitorActionPayload::new);

    public static MonitorActionPayload setMode(BlockPos masterPos, int modeOrdinal) {
        return new MonitorActionPayload(masterPos, ACTION_SET_MODE, modeOrdinal, 0, 0);
    }

    public static MonitorActionPayload setStrikeTarget(BlockPos masterPos, int x, int y, int z) {
        return new MonitorActionPayload(masterPos, ACTION_SET_STRIKE_TARGET, x, y, z);
    }

    public static MonitorActionPayload launchStrike(BlockPos masterPos, int x, int y, int z) {
        return new MonitorActionPayload(masterPos, ACTION_LAUNCH_STRIKE, x, y, z);
    }

    public static MonitorActionPayload connectFpv(BlockPos masterPos, int droneEntityId) {
        return new MonitorActionPayload(masterPos, ACTION_CONNECT_FPV, droneEntityId, 0, 0);
    }

    public static MonitorActionPayload relayTarget(BlockPos masterPos, int x, int y, int z) {
        return new MonitorActionPayload(masterPos, ACTION_RELAY_TARGET, x, y, z);
    }

    @Override
    public Type<MonitorActionPayload> type() {
        return TYPE;
    }
}
