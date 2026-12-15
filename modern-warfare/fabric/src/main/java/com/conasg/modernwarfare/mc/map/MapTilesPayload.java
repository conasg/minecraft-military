package com.conasg.modernwarfare.mc.map;

import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * S2C compressed batch of {@link com.conasg.modernwarfare.core.map.ChunkTile}s encoded via
 * {@link com.conasg.modernwarfare.core.map.RegionCodec#encodeTiles}.
 */
public record MapTilesPayload(
        String teamId,
        String dimensionId,
        long serverGameTick,
        boolean localUnsynced,
        byte[] compressedTiles
) implements CustomPacketPayload {

    public static final Type<MapTilesPayload> TYPE = new Type<>(ModernWarfare.id("map_tiles"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MapTilesPayload> CODEC =
            new StreamCodec<>() {
                @Override
                public MapTilesPayload decode(RegistryFriendlyByteBuf buf) {
                    String team = buf.readUtf();
                    String dim = buf.readUtf();
                    long tick = buf.readVarLong();
                    boolean local = buf.readBoolean();
                    byte[] bytes = buf.readByteArray(262_144);
                    return new MapTilesPayload(team, dim, tick, local, bytes);
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, MapTilesPayload p) {
                    buf.writeUtf(p.teamId == null ? "" : p.teamId);
                    buf.writeUtf(p.dimensionId == null ? "" : p.dimensionId);
                    buf.writeVarLong(p.serverGameTick);
                    buf.writeBoolean(p.localUnsynced);
                    buf.writeByteArray(p.compressedTiles == null ? new byte[0] : p.compressedTiles);
                }
            };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
