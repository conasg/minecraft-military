package com.conasg.modernwarfare.core.map;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-Java recon footprint calculator and per-player store-and-forward recon buffer.
 */
public final class ReconBuffer {

    private final Map<Long, ChunkTile> staged = new LinkedHashMap<>();

    public void stage(ChunkTile tile) {
        if (tile != null) {
            staged.put(tile.chunkKey(), tile);
        }
    }

    public int size() {
        return staged.size();
    }

    public boolean isEmpty() {
        return staged.isEmpty();
    }

    public Collection<ChunkTile> peekTiles() {
        return Collections.unmodifiableCollection(staged.values());
    }

    /** Drains all buffered tiles for upload to the team's master map upon re-entering relay range. */
    public List<ChunkTile> drainAll() {
        if (staged.isEmpty()) {
            return List.of();
        }
        List<ChunkTile> out = List.copyOf(staged.values());
        staged.clear();
        return out;
    }

    /** Discards all unsynced recon (invoked when a scout dies before returning to comms coverage). */
    public void clearOnDeath() {
        staged.clear();
    }

    /** Computes chunk survey radius for a drone based on altitude above ground level (AGL). */
    public static int droneRadiusForAgl(double aglBlocks) {
        if (aglBlocks < 18.0) {
            return 1;
        }
        if (aglBlocks < 42.0) {
            return 2;
        }
        if (aglBlocks < 78.0) {
            return 3;
        }
        if (aglBlocks < 120.0) {
            return 4;
        }
        return 5;
    }

    public static int playerOnFootRadius() {
        return 3;
    }

    public static int stationarySiteRadius() {
        return 1;
    }
}
