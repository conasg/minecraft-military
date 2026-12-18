package com.conasg.modernwarfare.mc.client.map;

import com.conasg.modernwarfare.core.map.ChunkTile;
import com.conasg.modernwarfare.core.map.MapColorGrade;
import com.conasg.modernwarfare.core.map.RegionCodec;
import com.conasg.modernwarfare.core.map.TacticalPoi;
import com.conasg.modernwarfare.mc.map.MapOverlayPayload;
import com.conasg.modernwarfare.mc.map.MapTilesPayload;
import com.conasg.modernwarfare.mc.map.MapViewportRequestPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Client-side mipmapped tile cache, live tactical overlay cache, and throttled viewport delta
 * requester shared by wall monitors ({@code RadarMonitorApp}, {@code StrikeMonitorApp}) and the
 * Handheld Tactical Tablet.
 */
public final class ClientMapStore {

    private static final long REQUEST_THROTTLE_MS = 650L;

    private static final Map<String, Map<Long, MapColorGrade.TileMips>> TILE_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, MapOverlayPayload> OVERLAYS = new ConcurrentHashMap<>();
    private static final Map<String, Long> LAST_REQ_MS = new ConcurrentHashMap<>();

    private static volatile long latestServerTick;
    private static final AtomicInteger REVISION = new AtomicInteger();

    private ClientMapStore() {
    }

    public static void clear() {
        TILE_CACHE.clear();
        OVERLAYS.clear();
        LAST_REQ_MS.clear();
        latestServerTick = 0L;
        REVISION.incrementAndGet();
    }

    public static int revision() {
        return REVISION.get();
    }

    public static long latestServerTick() {
        return latestServerTick;
    }

    public static void applyTiles(MapTilesPayload payload) {
        com.conasg.modernwarfare.mc.client.ClientTeamState.observeTeamId(payload.teamId());
        latestServerTick = Math.max(latestServerTick, payload.serverGameTick());
        List<ChunkTile> tiles;
        try {
            tiles = RegionCodec.decodeTiles(payload.compressedTiles());
        } catch (IOException e) {
            return;
        }
        if (tiles.isEmpty()) {
            return;
        }
        String key = storeKey(payload.teamId(), payload.dimensionId());
        Map<Long, MapColorGrade.TileMips> map = TILE_CACHE.computeIfAbsent(key, k -> new ConcurrentHashMap<>());
        for (ChunkTile tile : tiles) {
            MapColorGrade.TileMips existing = map.get(tile.chunkKey());
            // Never overwrite a synced team tile with an older unsynced local tile
            if (existing != null && !existing.localUnsynced() && payload.localUnsynced()
                    && existing.surveyedAtTick() >= tile.surveyedAtTick()) {
                continue;
            }
            map.put(tile.chunkKey(), MapColorGrade.buildMips(tile, payload.localUnsynced()));
        }
        REVISION.incrementAndGet();
    }

    public static void applyOverlay(MapOverlayPayload payload) {
        com.conasg.modernwarfare.mc.client.ClientTeamState.observeTeamId(payload.teamId());
        latestServerTick = Math.max(latestServerTick, payload.serverGameTick());
        OVERLAYS.put(storeKey(payload.teamId(), payload.dimensionId()), payload);
        REVISION.incrementAndGet();
    }

    @Nullable
    public static MapColorGrade.TileMips tile(String teamId, String dimId, int cx, int cz) {
        Map<Long, MapColorGrade.TileMips> map = TILE_CACHE.get(storeKey(teamId, dimId));
        return map == null ? null : map.get(ChunkTile.packChunkKey(cx, cz));
    }

    @Nullable
    public static MapOverlayPayload overlay(String teamId, String dimId) {
        return OVERLAYS.get(storeKey(teamId, dimId));
    }

    public static List<TacticalPoi> pois(String teamId, String dimId) {
        MapOverlayPayload ov = overlay(teamId, dimId);
        return ov != null ? ov.pois() : List.of();
    }

    public static List<MapOverlayPayload.PlayerMarker> players(String teamId, String dimId) {
        MapOverlayPayload ov = overlay(teamId, dimId);
        return ov != null ? ov.players() : List.of();
    }

    public static List<MapOverlayPayload.RelayMarker> relays(String teamId, String dimId) {
        MapOverlayPayload ov = overlay(teamId, dimId);
        return ov != null ? ov.relays() : List.of();
    }

    /** Throttled viewport delta request asking the server only for missing or newer chunk tiles. */
    public static void requestViewport(String teamId, String dimId, int minCx, int maxCx, int minCz, int maxCz) {
        if (teamId == null || teamId.isEmpty()) {
            return;
        }
        String key = storeKey(teamId, dimId);
        long now = System.currentTimeMillis();
        Long prev = LAST_REQ_MS.get(key);
        if (prev != null && (now - prev) < REQUEST_THROTTLE_MS) {
            return;
        }
        LAST_REQ_MS.put(key, now);

        // Clamp request bounds around viewport center
        int spanX = maxCx - minCx;
        if (spanX > 80) {
            int mid = (minCx + maxCx) >> 1;
            minCx = mid - 40;
            maxCx = mid + 40;
        }
        int spanZ = maxCz - minCz;
        if (spanZ > 80) {
            int mid = (minCz + maxCz) >> 1;
            minCz = mid - 40;
            maxCz = mid + 40;
        }

        Map<Long, MapColorGrade.TileMips> cached = TILE_CACHE.get(key);
        Map<Long, Long> known = new HashMap<>();
        if (cached != null && !cached.isEmpty()) {
            for (int cz = minCz; cz <= maxCz && known.size() < MapViewportRequestPayload.MAX_KNOWN_ENTRIES; cz++) {
                for (int cx = minCx; cx <= maxCx && known.size() < MapViewportRequestPayload.MAX_KNOWN_ENTRIES; cx++) {
                    long ck = ChunkTile.packChunkKey(cx, cz);
                    MapColorGrade.TileMips m = cached.get(ck);
                    if (m != null && !m.localUnsynced()) {
                        known.put(ck, m.surveyedAtTick());
                    }
                }
            }
        }

        long[] keys = new long[known.size()];
        long[] ticks = new long[known.size()];
        int idx = 0;
        for (Map.Entry<Long, Long> e : known.entrySet()) {
            keys[idx] = e.getKey();
            ticks[idx] = e.getValue();
            idx++;
        }
        ClientPlayNetworking.send(new MapViewportRequestPayload(teamId, minCx, maxCx, minCz, maxCz, keys, ticks));
    }

    private static String storeKey(String teamId, String dimId) {
        return (teamId == null ? "" : teamId) + "|" + (dimId == null ? "" : dimId);
    }
}
