package com.conasg.overpressure.mc.world;

import com.conasg.overpressure.core.world.VoxelMaterial;
import com.conasg.overpressure.core.world.VoxelWorldView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.jetbrains.annotations.Nullable;

/**
 * Immutable, thread-safe snapshot of loaded Minecraft {@link LevelChunkSection}s inside a blast sphere.
 *
 * <p><b>Zero-hitch {@code t = 0} capture:</b> on the main server thread, {@link #capture} performs
 * spherical section culling and O(1) {@link PalettedContainer#copy()} calls (a raw bit-packed
 * {@code long[]} array copy taking microseconds per section) with zero 4,096-voxel loops and zero
 * {@link BlockMaterialMapper#classify} calls on the main thread.
 *
 * <p>Background worker threads running {@link com.conasg.overpressure.core.sim.CraterRaytracer} and
 * {@link com.conasg.overpressure.core.sim.WavefrontSolver} index a flat 3D section array (zero
 * {@code Long} boxing) and lazily unpack touched sections off-thread, folding uniform solid/water
 * sections down to a single {@link VoxelMaterial} reference.
 */
public final class SubChunkSnapshotView implements VoxelWorldView {

    private static final class LazySection {
        final boolean hasFragile;
        final boolean hasFlammable;
        final boolean breaks;
        @Nullable
        private volatile PalettedContainer<BlockState> rawStates;
        @Nullable
        private volatile VoxelMaterial uniform;
        @Nullable
        private volatile VoxelMaterial[] cells;

        LazySection(PalettedContainer<BlockState> rawStates, boolean hasFragile, boolean hasFlammable,
                    boolean breaks) {
            this.rawStates = rawStates;
            this.hasFragile = hasFragile;
            this.hasFlammable = hasFlammable;
            this.breaks = breaks;
        }

        private LazySection(VoxelMaterial uniform) {
            this.uniform = uniform;
            this.hasFragile = uniform.isFragile();
            this.hasFlammable = uniform.flammable();
            this.breaks = uniform.breaksUnderPressure();
        }

        VoxelMaterial get(int lx, int ly, int lz) {
            VoxelMaterial u = uniform;
            if (u != null) {
                return u;
            }
            VoxelMaterial[] arr = cells;
            if (arr != null) {
                return arr[(ly << 8) | (lz << 4) | lx];
            }
            unpack();
            u = uniform;
            if (u != null) {
                return u;
            }
            arr = cells;
            return arr != null ? arr[(ly << 8) | (lz << 4) | lx] : VoxelMaterial.AIR;
        }

        private synchronized void unpack() {
            if (uniform != null || cells != null) {
                return;
            }
            PalettedContainer<BlockState> states = rawStates;
            if (states == null) {
                uniform = VoxelMaterial.AIR;
                return;
            }
            VoxelMaterial first = BlockMaterialMapper.classify(states.get(0, 0, 0));
            VoxelMaterial[] unpacked = null;
            for (int ly = 0; ly < 16; ly++) {
                int yOff = ly << 8;
                for (int lz = 0; lz < 16; lz++) {
                    int yzOff = yOff | (lz << 4);
                    for (int lx = 0; lx < 16; lx++) {
                        VoxelMaterial mat = BlockMaterialMapper.classify(states.get(lx, ly, lz));
                        if (unpacked == null) {
                            if (mat == first) {
                                continue;
                            }
                            unpacked = new VoxelMaterial[4096];
                            int idx = yzOff | lx;
                            java.util.Arrays.fill(unpacked, 0, idx, first);
                            unpacked[idx] = mat;
                        } else {
                            unpacked[yzOff | lx] = mat;
                        }
                    }
                }
            }
            if (unpacked == null) {
                uniform = first;
            } else {
                cells = unpacked;
            }
            rawStates = null; // Release copied PalettedContainer for immediate GC
        }
    }

    private static final LazySection EMPTY_SECTION = new LazySection(VoxelMaterial.AIR);

    private final int minY;
    private final int maxY;
    private final int minCX;
    private final int minSecY;
    private final int minCZ;
    private final int sizeX;
    private final int sizeY;
    private final int sizeZ;
    private final LazySection[] sections;
    /** 8-bit unloaded-neighbor mask per chunk column (bits 0..3 = ±1 chunk, bits 4..7 = ±2 chunks). */
    private final byte[] unloadedEdgeMask;
    private final int capturedCount;

    private SubChunkSnapshotView(
            int minY, int maxY,
            int minCX, int minSecY, int minCZ,
            int sizeX, int sizeY, int sizeZ,
            LazySection[] sections,
            byte[] unloadedEdgeMask,
            int capturedCount) {
        this.minY = minY;
        this.maxY = maxY;
        this.minCX = minCX;
        this.minSecY = minSecY;
        this.minCZ = minCZ;
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.sections = sections;
        this.unloadedEdgeMask = unloadedEdgeMask;
        this.capturedCount = capturedCount;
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

        int sizeX = Math.max(1, maxCX - minCX + 1);
        int sizeY = Math.max(1, maxSecY - minSecY + 1);
        int sizeZ = Math.max(1, maxCZ - minCZ + 1);
        LazySection[] grid = new LazySection[sizeX * sizeY * sizeZ];
        byte[] edgeMask = new byte[sizeX * sizeZ];

        // Spherical culling radius with a 1-section (16-block) margin for diagonal diffraction & rims
        double cullR = radiusBlocks + 24.0;
        double cullRSq = cullR * cullR;
        int captured = 0;

        for (int cx = minCX; cx <= maxCX; cx++) {
            double dx = closestAxisDist(originX, cx << 4, (cx << 4) + 15);
            double dxSq = dx * dx;
            if (dxSq > cullRSq) {
                continue;
            }
            for (int cz = minCZ; cz <= maxCZ; cz++) {
                double dz = closestAxisDist(originZ, cz << 4, (cz << 4) + 15);
                double horizSq = dxSq + dz * dz;
                if (horizSq > cullRSq || !LoadedLand.has(level, cx, cz)) {
                    continue;
                }
                LevelChunk chunk = level.getChunk(cx, cz);
                LevelChunkSection[] chunkSections = chunk.getSections();
                int xOff = (cx - minCX) * sizeZ + (cz - minCZ);

                int mask = 0;
                if (!LoadedLand.has(level, cx - 1, cz)) mask |= 1;
                if (!LoadedLand.has(level, cx + 1, cz)) mask |= 2;
                if (!LoadedLand.has(level, cx, cz - 1)) mask |= 4;
                if (!LoadedLand.has(level, cx, cz + 1)) mask |= 8;
                if (!LoadedLand.has(level, cx - 2, cz)) mask |= 16;
                if (!LoadedLand.has(level, cx + 2, cz)) mask |= 32;
                if (!LoadedLand.has(level, cx, cz - 2)) mask |= 64;
                if (!LoadedLand.has(level, cx, cz + 2)) mask |= 128;
                edgeMask[xOff] = (byte) mask;

                for (int sy = minSecY; sy <= maxSecY; sy++) {
                    double dy = closestAxisDist(originY, sy << 4, (sy << 4) + 15);
                    if (horizSq + dy * dy > cullRSq) {
                        continue;
                    }
                    int arrayIdx = level.getSectionIndexFromSectionY(sy);
                    if (arrayIdx < 0 || arrayIdx >= chunkSections.length) {
                        continue;
                    }
                    LevelChunkSection sec = chunkSections[arrayIdx];
                    int flatIdx = (sy - minSecY) * (sizeX * sizeZ) + xOff;
                    if (sec == null || sec.hasOnlyAir()) {
                        grid[flatIdx] = EMPTY_SECTION;
                        captured++;
                        continue;
                    }
                    boolean maybeFragile = sec.maybeHas(BlockMaterialMapper::isFragile);
                    boolean maybeFlammable = sec.maybeHas(BlockMaterialMapper::isFlammable);
                    grid[flatIdx] = new LazySection(sec.getStates().copy(), maybeFragile, maybeFlammable,
                            sec.maybeHas(state -> BlockMaterialMapper.classify(state).breaksUnderPressure()));
                    captured++;
                }
            }
        }
        return new SubChunkSnapshotView(minY, maxY, minCX, minSecY, minCZ, sizeX, sizeY, sizeZ, grid, edgeMask, captured);
    }

    @Nullable
    private LazySection sectionAt(int cx, int sy, int cz) {
        int ix = cx - minCX;
        int iy = sy - minSecY;
        int iz = cz - minCZ;
        if (ix < 0 || ix >= sizeX || iy < 0 || iy >= sizeY || iz < 0 || iz >= sizeZ) {
            return null;
        }
        return sections[(iy * sizeX + ix) * sizeZ + iz];
    }

    @Override
    public VoxelMaterial get(int x, int y, int z) {
        if (y < minY || y > maxY) {
            return VoxelMaterial.AIR;
        }
        LazySection sec = sectionAt(x >> 4, y >> 4, z >> 4);
        if (sec == null) {
            return VoxelMaterial.AIR;
        }
        return sec.get(x & 15, y & 15, z & 15);
    }

    @Override
    public boolean isLoaded(int x, int y, int z) {
        if (y < minY || y > maxY) {
            return false;
        }
        return sectionAt(x >> 4, y >> 4, z >> 4) != null;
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
        LazySection sec = sectionAt(chunkX, sectionY, chunkZ);
        return sec != null && sec.hasFragile;
    }

    @Override
    public boolean sectionMaybeBreaks(int chunkX, int sectionY, int chunkZ) {
        LazySection sec = sectionAt(chunkX, sectionY, chunkZ);
        return sec != null && sec.breaks;
    }

    @Override
    public boolean sectionMaybeHasFlammable(int chunkX, int sectionY, int chunkZ) {
        LazySection sec = sectionAt(chunkX, sectionY, chunkZ);
        return sec != null && sec.hasFlammable;
    }

    @Override
    public double loadedBoundaryFeather(int x, int z) {
        int ix = (x >> 4) - minCX;
        int iz = (z >> 4) - minCZ;
        if (ix < 0 || ix >= sizeX || iz < 0 || iz >= sizeZ) {
            return 0.0;
        }
        int mask = unloadedEdgeMask[ix * sizeZ + iz] & 0xFF;
        if (mask == 0) {
            return 1.0;
        }
        int lx = x & 15;
        int lz = z & 15;
        int d = 32;
        if ((mask & 1) != 0) d = Math.min(d, lx);
        if ((mask & 2) != 0) d = Math.min(d, 15 - lx);
        if ((mask & 4) != 0) d = Math.min(d, lz);
        if ((mask & 8) != 0) d = Math.min(d, 15 - lz);
        if ((mask & 16) != 0) d = Math.min(d, lx + 16);
        if ((mask & 32) != 0) d = Math.min(d, 31 - lx);
        if ((mask & 64) != 0) d = Math.min(d, lz + 16);
        if ((mask & 128) != 0) d = Math.min(d, 31 - lz);
        if (d >= 24) {
            return 1.0;
        }
        double t = d / 24.0;
        return t * t * (3.0 - 2.0 * t);
    }

    public int capturedSectionCount() {
        return capturedCount;
    }

    private static double closestAxisDist(int p, int min, int max) {
        if (p < min) return min - p;
        if (p > max) return p - max;
        return 0.0;
    }
}
