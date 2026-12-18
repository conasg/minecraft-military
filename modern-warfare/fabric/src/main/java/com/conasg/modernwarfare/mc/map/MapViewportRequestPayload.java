package com.conasg.modernwarfare.mc.map;

import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C2S request from a wall monitor or handheld tablet asking the server for missing/updated chunks
 * within its visible chunk bounds.
 */
public record MapViewportRequestPayload(
        String teamId,
        int minCx,
        int maxCx,
        int minCz,
        int maxCz,
        long[] knownChunkKeys,
        long[] knownTicks
) implements CustomPacketPayload {

    public static final int MAX_KNOWN_ENTRIES = 1024;
    public static final Type<MapViewportRequestPayload> TYPE =
            new Type<>(ModernWarfare.id("map_viewport_req"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MapViewportRequestPayload> CODEC =
            new StreamCodec<>() {
                @Override
                public MapViewportRequestPayload decode(RegistryFriendlyByteBuf buf) {
                    String team = buf.readUtf(64);
                    int minCx = buf.readVarInt();
                    int maxCx = buf.readVarInt();
                    int minCz = buf.readVarInt();
                    int maxCz = buf.readVarInt();
                    int n = Math.min(MAX_KNOWN_ENTRIES, Math.max(0, buf.readVarInt()));
                    long[] keys = new long[n];
                    long[] ticks = new long[n];
                    for (int i = 0; i < n; i++) {
                        keys[i] = buf.readLong();
                        ticks[i] = buf.readVarLong();
                    }
                    return new MapViewportRequestPayload(team, minCx, maxCx, minCz, maxCz, keys, ticks);
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, MapViewportRequestPayload p) {
                    buf.writeUtf(p.teamId == null ? "" : p.teamId, 64);
                    buf.writeVarInt(p.minCx);
                    buf.writeVarInt(p.maxCx);
                    buf.writeVarInt(p.minCz);
                    buf.writeVarInt(p.maxCz);
                    int n = p.knownChunkKeys == null ? 0 : Math.min(MAX_KNOWN_ENTRIES, p.knownChunkKeys.length);
                    buf.writeVarInt(n);
                    for (int i = 0; i < n; i++) {
                        buf.writeLong(p.knownChunkKeys[i]);
                        buf.writeVarLong(p.knownTicks[i]);
                    }
                }
            };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
