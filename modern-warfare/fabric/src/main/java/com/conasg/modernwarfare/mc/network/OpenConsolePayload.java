package com.conasg.modernwarfare.mc.network;

import com.conasg.modernwarfare.mc.ModernWarfare;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Server → client: open the fire-control console UI for the console at {@code pos}. */
public record OpenConsolePayload(BlockPos pos) implements CustomPacketPayload {

    public static final Type<OpenConsolePayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(ModernWarfare.MOD_ID, "open_console"));

    public static final StreamCodec<RegistryFriendlyByteBuf, OpenConsolePayload> CODEC =
            StreamCodec.composite(BlockPos.STREAM_CODEC, OpenConsolePayload::pos, OpenConsolePayload::new);

    @Override
    public Type<OpenConsolePayload> type() {
        return TYPE;
    }
}
