package com.conasg.modernwarfare.core.map;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TacticalMapCoreTest {

    private static ChunkTile sampleTile(int cx, int cz, long tick, byte color, short baseY) {
        byte[] colors = new byte[ChunkTile.PIXELS];
        short[] heights = new short[ChunkTile.PIXELS];
        for (int dz = 0; dz < 16; dz++) {
            for (int dx = 0; dx < 16; dx++) {
                colors[(dz << 4) | dx] = color;
                heights[(dz << 4) | dx] = (short) (baseY + dz);
            }
        }
        return new ChunkTile(cx, cz, tick, colors, heights);
    }

    @Test
    void compactAgeFormatsRealPlayTimeMinutes() {
        ChunkTile tile = sampleTile(0, 0, 1000L, (byte) 1, (short) 64);
        assertEquals("0", tile.formatAgeCompact(1000L));
        assertEquals("0", tile.formatAgeCompact(2199L));
        assertEquals("1m", tile.formatAgeCompact(2200L));
        assertEquals("45m", tile.formatAgeCompact(1000L + 45 * 1200L));
        assertEquals("2h", tile.formatAgeCompact(1000L + 125 * 1200L));
        assertEquals("1d", tile.formatAgeCompact(1000L + 1500 * 1200L));
    }

    @Test
    void regionCodecCompressesAndRoundTripsTiles() throws IOException {
        ChunkTile a = sampleTile(-3, 5, 5000L, (byte) 1, (short) 64);
        ChunkTile b = sampleTile(-2, 5, 6200L, (byte) 12, (short) 62);
        byte[] bytes = RegionCodec.encodeTiles(List.of(a, b));
        assertTrue(bytes.length < 400, "GZIP compression should shrink 2 tiles well below 400B, got " + bytes.length);

        List<ChunkTile> decoded = RegionCodec.decodeTiles(bytes);
        assertEquals(2, decoded.size());
        assertEquals(-3, decoded.get(0).chunkX());
        assertEquals(5, decoded.get(0).chunkZ());
        assertEquals(5000L, decoded.get(0).surveyedAtTick());
        assertEquals(64 + 7, decoded.get(0).height(3, 7));
        assertEquals(12, decoded.get(1).colorId(0, 0));
    }

    @Test
    void reconBufferStagesDrainsAndWipesOnDeath() {
        ReconBuffer buf = new ReconBuffer();
        buf.stage(sampleTile(1, 2, 100L, (byte) 1, (short) 65));
        buf.stage(sampleTile(1, 3, 120L, (byte) 11, (short) 80));
        assertEquals(2, buf.size());

        // Death wipes all unsynced recon
        buf.clearOnDeath();
        assertTrue(buf.isEmpty());

        // Re-scout and return to relay -> drain uploads all
        buf.stage(sampleTile(4, 4, 200L, (byte) 2, (short) 70));
        List<ChunkTile> uploaded = buf.drainAll();
        assertEquals(1, uploaded.size());
        assertTrue(buf.isEmpty());
    }

    @Test
    void teamMapIndexViewportDeltaAndSurfaceYAndPois() {
        TeamMapIndex index = new TeamMapIndex();
        ChunkTile t1 = sampleTile(0, 0, 1000L, (byte) 1, (short) 70);
        ChunkTile t2 = sampleTile(1, 0, 2000L, (byte) 11, (short) 90);
        index.putTile(t1, true);
        index.putTile(t2, true);

        // Surface Y lookup works on surveyed chunks and is empty on fog-of-war
        assertEquals(75, index.surveyedSurfaceY(3, 5).orElseThrow());
        assertTrue(index.surveyedSurfaceY(500, 500).isEmpty());

        // Viewport delta skips already up-to-date tiles
        var delta = index.queryViewport(-2, 2, -2, 2, Map.of(t1.chunkKey(), 1000L), 64);
        assertEquals(1, delta.size());
        assertEquals(t2.chunkKey(), delta.getFirst().chunkKey());

        // NATO POI CRUD
        UUID pid = UUID.randomUUID();
        TacticalPoi poi = new TacticalPoi(pid, "SAM ALPHA", 120, -45,
                TacticalPoi.Priority.HIGH_HOSTILE, TacticalPoi.Category.SAM, "Forest", 1500L, "Radar active");
        index.upsertPoi(poi, true);
        assertEquals(1, index.allPois().size());
        assertEquals("SAM ALPHA", index.getPoi(pid).title());
        assertTrue(index.deletePoi(pid));
        assertTrue(index.allPois().isEmpty());
    }

    @Test
    void mapColorGradeProducesSlopeShadingAndAllMipLevels() {
        ChunkTile hill = sampleTile(0, 0, 100L, (byte) 1, (short) 64);
        var mips = MapColorGrade.buildMips(hill, false);
        assertEquals(256, mips.mip16().length);
        assertEquals(64, mips.mip8().length);
        assertEquals(16, mips.mip4().length);
        assertEquals(4, mips.mip2().length);
        assertNotEquals(0, mips.mip1());
        // Slope shading: dz=1 is higher than dz=0 so it should be brighter than flat dz=0
        assertNotEquals(mips.mip16()[0], mips.mip16()[16]);

        // Isolated single lava/fire block at (dx=3, dz=5) must NOT smear horizontally to (dx=4..15, dz=5)
        byte[] colors = new byte[ChunkTile.PIXELS];
        short[] heights = new short[ChunkTile.PIXELS];
        java.util.Arrays.fill(colors, (byte) 1); // grass
        java.util.Arrays.fill(heights, (short) 64);
        colors[(5 << 4) | 3] = 4; // FIRE at (3,5)
        ChunkTile spot = new ChunkTile(0, 0, 200L, colors, heights);
        var spotMips = MapColorGrade.buildMips(spot, false);
        int grassCol = spotMips.sample(0, 5, 24.0);
        int fireCol = spotMips.sample(3, 5, 24.0);
        assertNotEquals(grassCol, fireCol);
        for (int dx = 4; dx < 16; dx++) {
            assertEquals(grassCol, spotMips.sample(dx, 5, 24.0), "Pixel (" + dx + ",5) must stay grass");
        }
    }

    @Test
    void teamMapIndexEnforcesPoiCapWhileAllowingUpdates() {
        TeamMapIndex index = new TeamMapIndex();
        UUID firstId = null;
        for (int i = 0; i < TeamMapIndex.MAX_POIS_PER_TEAM; i++) {
            UUID id = UUID.randomUUID();
            if (i == 0) {
                firstId = id;
            }
            assertTrue(index.upsertPoi(new TacticalPoi(id, "P" + i, i * 10, 0,
                    TacticalPoi.Priority.HIGH_HOSTILE, TacticalPoi.Category.SAM, "Op", 100L, ""), true));
        }
        assertEquals(TeamMapIndex.MAX_POIS_PER_TEAM, index.allPois().size());

        // Inserting beyond cap fails cleanly
        assertFalse(index.upsertPoi(new TacticalPoi(UUID.randomUUID(), "OVERFLOW", 0, 0,
                TacticalPoi.Priority.HIGH_HOSTILE, TacticalPoi.Category.SAM, "Op", 200L, ""), true));
        assertEquals(TeamMapIndex.MAX_POIS_PER_TEAM, index.allPois().size());

        // Updating an existing POI at capacity still succeeds
        assertTrue(index.upsertPoi(new TacticalPoi(firstId, "UPDATED", 5, 5,
                TacticalPoi.Priority.HIGH_HOSTILE, TacticalPoi.Category.SAM, "Op", 100L, "edited"), true));
        assertEquals("UPDATED", index.getPoi(firstId).title());
    }
}
