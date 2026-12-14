package com.conasg.modernwarfare.mc.network;

import com.conasg.modernwarfare.mc.ModernWarfare;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Client → server: set the console at {@code pos} to aim at ({@code x},{@code y},{@code z}); if
 * {@code launch} is true, also salvo-fire its wired tubes.
 */
public record ConsoleActionPayload(BlockPos pos, int x, int y, int z, boolean launch) implements CustomPacketPayload {

    public static final Type<ConsoleActionPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ModernWarfare.MOD_ID, "console_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ConsoleActionPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ConsoleActionPayload::pos,
            ByteBufCodecs.VAR_INT, ConsoleActionPayload::x,
            ByteBufCodecs.VAR_INT, ConsoleActionPayload::y,
            ByteBufCodecs.VAR_INT, ConsoleActionPayload::z,
            ByteBufCodecs.BOOL, ConsoleActionPayload::launch,
            ConsoleActionPayload::new);

    @Override
    public Type<ConsoleActionPayload> type() {
        return TYPE;
    }
}
