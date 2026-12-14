package com.conasg.overpressure.mc.world;

import com.conasg.overpressure.core.world.VoxelMaterial;
import com.conasg.overpressure.core.world.VoxelWorldView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.HashMap;
import java.util.Map;

/**
 * Immutable, thread-safe snapshot of loaded Minecraft {@link LevelChunkSection}s inside a blast AABB.
 *
 * <p>Built synchronously on the main server thread (skipping empty sections in O(1) and never
 * forcing chunk generation), then read lock-free by background worker threads running
 * {@link com.conasg.overpressure.core.sim.CraterRaytracer} and
 * {@link com.conasg.overpressure.core.sim.WavefrontSolver}.
 */
public final class SubChunkSnapshotView implements VoxelWorldView {

    private static final class SectionSnapshot {
        final VoxelMaterial[] cells; // null means uniform all-AIR section
        final boolean hasFragile;
        final boolean hasFlammable;

        SectionSnapshot(VoxelMaterial[] cells, boolean hasFragile, boolean hasFlammable) {
            this.cells = cells;
            this.hasFragile = hasFragile;
            this.hasFlammable = hasFlammable;
        }
    }

    private static final SectionSnapshot EMPTY_SECTION = new SectionSnapshot(null, false, false);

    private final int minY;
    private final int maxY;
    private final Map<Long, SectionSnapshot> sections;

    private SubChunkSnapshotView(int minY, int maxY, Map<Long, SectionSnapshot> sections) {
        this.minY = minY;
        this.maxY = maxY;
        this.sections = sections;
    }

    /**
     * Captures a read-only voxel snapshot around {@code (originX, originY, originZ)} up to {@code radiusBlocks}.
     * Must be invoked on the main server thread.
     */
    public static SubChunkSnapshotView capture(
            ServerLevel level, int originX, int originY, int originZ, int radiusBlocks) {

        int minY = level.getMinY();
        int maxY = level.getMaxY();

        int minCX = (originX - radiusBlocks) >> 4;
        int maxCX = (originX + radiusBlocks) >> 4;
        int minCZ = (originZ - radiusBlocks) >> 4;
        int maxCZ = (originZ + radiusBlocks) >> 4;

        int minSecY = Math.max(level.getMinSectionY(), (originY - radiusBlocks) >> 4);
        int maxSecY = Math.min(level.getMaxSectionY(), (originY + radiusBlocks) >> 4);

        Map<Long, SectionSnapshot> map = new HashMap<>();

        for (int cx = minCX; cx <= maxCX; cx++) {
            for (int cz = minCZ; cz <= maxCZ; cz++) {
                if (!level.hasChunk(cx, cz)) {
                    continue;
                }
                LevelChunk chunk = level.getChunk(cx, cz);
                LevelChunkSection[] chunkSections = chunk.getSections();

                for (int sy = minSecY; sy <= maxSecY; sy++) {
                    int arrayIdx = level.getSectionIndexFromSectionY(sy);
                    if (arrayIdx < 0 || arrayIdx >= chunkSections.length) {
                        continue;
                    }
                    LevelChunkSection sec = chunkSections[arrayIdx];
                    long key = packKey(cx, sy, cz);
                    if (sec == null || sec.hasOnlyAir()) {
                        map.put(key, EMPTY_SECTION);
                        continue;
                    }

                    // O(1) palette checks for fragile blocks and flammable structures
                    boolean maybeFragile = sec.maybeHas(BlockMaterialMapper::isFragile);
                    boolean maybeFlammable = sec.maybeHas(BlockMaterialMapper::isFlammable);
                    VoxelMaterial[] cells = new VoxelMaterial[4096];
                    for (int ly = 0; ly < 16; ly++) {
                        int yOff = ly << 8;
                        for (int lz = 0; lz < 16; lz++) {
                            int yzOff = yOff | (lz << 4);
                            for (int lx = 0; lx < 16; lx++) {
                                BlockState state = sec.getBlockState(lx, ly, lz);
                                cells[yzOff | lx] = BlockMaterialMapper.classify(state);
                            }
                        }
                    }
                    map.put(key, new SectionSnapshot(cells, maybeFragile, maybeFlammable));
                }
            }
        }
        return new SubChunkSnapshotView(minY, maxY, map);
    }

    @Override
    public VoxelMaterial get(int x, int y, int z) {
        if (y < minY || y > maxY) {
            return VoxelMaterial.AIR;
        }
        SectionSnapshot sec = sections.get(packKey(x >> 4, y >> 4, z >> 4));
        if (sec == null || sec.cells == null) {
            return VoxelMaterial.AIR;
        }
        return sec.cells[((y & 15) << 8) | ((z & 15) << 4) | (x & 15)];
    }

    @Override
    public boolean isLoaded(int x, int y, int z) {
        if (y < minY || y > maxY) {
            return false;
        }
        return sections.containsKey(packKey(x >> 4, y >> 4, z >> 4));
    }

    @Override
    public int minY() {
        return minY;
    }

    @Override
    public int maxY() {
        return maxY;
    }

    @Override
    public boolean sectionMaybeHasFragile(int chunkX, int sectionY, int chunkZ) {
        SectionSnapshot sec = sections.get(packKey(chunkX, sectionY, chunkZ));
        return sec != null && sec.hasFragile;
    }

    @Override
    public boolean sectionMaybeHasFlammable(int chunkX, int sectionY, int chunkZ) {
        SectionSnapshot sec = sections.get(packKey(chunkX, sectionY, chunkZ));
        return sec != null && sec.hasFlammable;
    }

    public int capturedSectionCount() {
        return sections.size();
    }

    private static long packKey(int cx, int sy, int cz) {
        // Pack signed 22-bit chunkX, 20-bit sectionY, 22-bit chunkZ into 64 bits
        return (((long) cx & 0x3FFFFFL) << 42)
                | (((long) sy & 0xFFFFFL) << 22)
                | ((long) cz & 0x3FFFFFL);
    }
}
