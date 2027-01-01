package com.conasg.modernwarfare.mc.map;

import com.conasg.modernwarfare.core.comms.BaseLink;
import com.conasg.modernwarfare.core.map.TacticalPoi;
import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * S2C live tactical overlay snapshot: shared team POIs, transponder-tracked players, active relay
 * coverage bubbles, and the local player's comms link &amp; recon buffer status.
 */
public record MapOverlayPayload(
        String teamId,
        String dimensionId,
        long serverGameTick,
        int selfSignalPercent,
        BaseLink.State selfLink,
        boolean selfJamDominated,
        int selfBufferedTiles,
        List<TacticalPoi> pois,
        List<PlayerMarker> players,
        List<RelayMarker> relays
) implements CustomPacketPayload {

    public record PlayerMarker(
            UUID uuid,
            String name,
            double x,
            double z,
            float yawDeg,
            boolean live,
            long lastSeenTick,
            boolean transmittingRadio
    ) {
    }

    /**
     * A field relay or base station.
     *
     * @param rangeBlocks    0 for one that has no antenna, or reaches everywhere
     * @param batteryPercent -1 if it needs none
     */
    public record RelayMarker(int x, int z, int rangeBlocks, boolean operational, int batteryPercent, boolean base) {
    }

    public static final Type<MapOverlayPayload> TYPE = new Type<>(ModernWarfare.id("map_overlay"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MapOverlayPayload> CODEC =
            new StreamCodec<>() {
                @Override
                public MapOverlayPayload decode(RegistryFriendlyByteBuf buf) {
                    String team = buf.readUtf();
                    String dim = buf.readUtf();
                    long tick = buf.readVarLong();
                    int sig = buf.readVarInt();
                    BaseLink.State link = BaseLink.State.of(buf.readVarInt());
                    boolean jam = buf.readBoolean();
                    int bufCount = buf.readVarInt();

                    int poiCount = Math.min(512, Math.max(0, buf.readVarInt()));
                    List<TacticalPoi> pois = new ArrayList<>(poiCount);
                    for (int i = 0; i < poiCount; i++) {
                        pois.add(new TacticalPoi(
                                buf.readUUID(),
                                buf.readUtf(),
                                buf.readVarInt(),
                                buf.readVarInt(),
                                TacticalPoi.Priority.byId(buf.readUtf()),
                                TacticalPoi.Category.byId(buf.readUtf()),
                                buf.readUtf(),
                                buf.readVarLong(),
                                buf.readUtf()));
                    }

                    int pCount = Math.min(256, Math.max(0, buf.readVarInt()));
                    List<PlayerMarker> players = new ArrayList<>(pCount);
                    for (int i = 0; i < pCount; i++) {
                        players.add(new PlayerMarker(
                                buf.readUUID(),
                                buf.readUtf(),
                                buf.readDouble(),
                                buf.readDouble(),
                                buf.readFloat(),
                                buf.readBoolean(),
                                buf.readVarLong(),
                                buf.readBoolean()));
                    }

                    int rCount = Math.min(256, Math.max(0, buf.readVarInt()));
                    List<RelayMarker> relays = new ArrayList<>(rCount);
                    for (int i = 0; i < rCount; i++) {
                        relays.add(new RelayMarker(
                                buf.readVarInt(),
                                buf.readVarInt(),
                                buf.readVarInt(),
                                buf.readBoolean(),
                                buf.readVarInt(),
                                buf.readBoolean()));
                    }

                    return new MapOverlayPayload(team, dim, tick, sig, link, jam, bufCount, pois, players, relays);
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, MapOverlayPayload p) {
                    buf.writeUtf(p.teamId == null ? "" : p.teamId);
                    buf.writeUtf(p.dimensionId == null ? "" : p.dimensionId);
                    buf.writeVarLong(p.serverGameTick);
                    buf.writeVarInt(p.selfSignalPercent);
                    buf.writeVarInt(p.selfLink.ordinal());
                    buf.writeBoolean(p.selfJamDominated);
                    buf.writeVarInt(p.selfBufferedTiles);

                    buf.writeVarInt(p.pois.size());
                    for (TacticalPoi poi : p.pois) {
                        buf.writeUUID(poi.id());
                        buf.writeUtf(poi.title());
                        buf.writeVarInt(poi.x());
                        buf.writeVarInt(poi.z());
                        buf.writeUtf(poi.priority().id());
                        buf.writeUtf(poi.category().id());
                        buf.writeUtf(poi.ownerName());
                        buf.writeVarLong(poi.createdAtTick());
                        buf.writeUtf(poi.notes());
                    }

                    buf.writeVarInt(p.players.size());
                    for (PlayerMarker m : p.players) {
                        buf.writeUUID(m.uuid());
                        buf.writeUtf(m.name());
                        buf.writeDouble(m.x());
                        buf.writeDouble(m.z());
                        buf.writeFloat(m.yawDeg());
                        buf.writeBoolean(m.live());
                        buf.writeVarLong(m.lastSeenTick());
                        buf.writeBoolean(m.transmittingRadio());
                    }

                    buf.writeVarInt(p.relays.size());
                    for (RelayMarker r : p.relays) {
                        buf.writeVarInt(r.x());
                        buf.writeVarInt(r.z());
                        buf.writeVarInt(r.rangeBlocks());
                        buf.writeBoolean(r.operational());
                        buf.writeVarInt(r.batteryPercent());
                        buf.writeBoolean(r.base());
                    }
                }
            };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
