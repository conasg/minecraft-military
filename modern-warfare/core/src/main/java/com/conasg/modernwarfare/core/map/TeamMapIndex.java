package com.conasg.modernwarfare.core.map;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * In-memory per-(team, dimension) authoritative index of surveyed {@link ChunkTile}s,
 * dirty region tracking for lazy disk persistence, and shared {@link TacticalPoi}s.
 */
public final class TeamMapIndex {

    public static final int MAX_POIS_PER_TEAM = 128;

    private final Map<Long, ChunkTile> tiles = new LinkedHashMap<>();
    private final Set<RegionCodec.RegionKey> dirtyRegions = new HashSet<>();
    private final Map<UUID, TacticalPoi> pois = new LinkedHashMap<>();
    private boolean poisDirty;

    public void putTile(ChunkTile tile, boolean markDirty) {
        if (tile == null) {
            return;
        }
        tiles.put(tile.chunkKey(), tile);
        if (markDirty) {
            dirtyRegions.add(RegionCodec.RegionKey.ofChunk(tile.chunkX(), tile.chunkZ()));
        }
    }

    public ChunkTile getTile(int cx, int cz) {
        return tiles.get(ChunkTile.packChunkKey(cx, cz));
    }

    public boolean hasTile(int cx, int cz) {
        return tiles.containsKey(ChunkTile.packChunkKey(cx, cz));
    }

    public int tileCount() {
        return tiles.size();
    }

    /** Looks up the surveyed surface Y at world coordinates {@code (wx, wz)}, or empty if unsurveyed. */
    public Optional<Integer> surveyedSurfaceY(int wx, int wz) {
        int cx = Math.floorDiv(wx, 16);
        int cz = Math.floorDiv(wz, 16);
        ChunkTile tile = getTile(cx, cz);
        if (tile == null) {
            return Optional.empty();
        }
        int dx = Math.floorMod(wx, 16);
        int dz = Math.floorMod(wz, 16);
        return Optional.of((int) tile.height(dx, dz));
    }

    /** Collects tiles inside chunk bounds {@code [minCx..maxCx] × [minCz..maxCz]} newer than known client timestamps. */
    public List<ChunkTile> queryViewport(int minCx, int maxCx, int minCz, int maxCz,
                                         Map<Long, Long> clientKnownTicks, int maxCount) {
        List<ChunkTile> out = new ArrayList<>();
        for (int cz = minCz; cz <= maxCz; cz++) {
            for (int cx = minCx; cx <= maxCx; cx++) {
                long key = ChunkTile.packChunkKey(cx, cz);
                ChunkTile tile = tiles.get(key);
                if (tile == null) {
                    continue;
                }
                Long known = clientKnownTicks != null ? clientKnownTicks.get(key) : null;
                if (known == null || known < tile.surveyedAtTick()) {
                    out.add(tile);
                    if (out.size() >= maxCount) {
                        return out;
                    }
                }
            }
        }
        return out;
    }

    /** Returns all tiles belonging to a {@code 32×32} region for disk flushing. */
    public List<ChunkTile> tilesInRegion(RegionCodec.RegionKey rk) {
        List<ChunkTile> out = new ArrayList<>();
        for (ChunkTile tile : tiles.values()) {
            if (RegionCodec.RegionKey.ofChunk(tile.chunkX(), tile.chunkZ()).equals(rk)) {
                out.add(tile);
            }
        }
        return out;
    }

    public Set<RegionCodec.RegionKey> drainDirtyRegions() {
        if (dirtyRegions.isEmpty()) {
            return Set.of();
        }
        Set<RegionCodec.RegionKey> out = Set.copyOf(dirtyRegions);
        dirtyRegions.clear();
        return out;
    }

    // --- Shared Team POIs ---

    public Collection<TacticalPoi> allPois() {
        return Collections.unmodifiableCollection(pois.values());
    }

    public TacticalPoi getPoi(UUID id) {
        return pois.get(id);
    }

    public boolean upsertPoi(TacticalPoi poi, boolean markDirty) {
        if (poi == null) {
            return false;
        }
        if (!pois.containsKey(poi.id()) && pois.size() >= MAX_POIS_PER_TEAM) {
            return false;
        }
        pois.put(poi.id(), poi);
        if (markDirty) {
            poisDirty = true;
        }
        return true;
    }

    public boolean deletePoi(UUID id) {
        if (id != null && pois.remove(id) != null) {
            poisDirty = true;
            return true;
        }
        return false;
    }

    public boolean consumePoisDirty() {
        boolean was = poisDirty;
        poisDirty = false;
        return was;
    }
}
