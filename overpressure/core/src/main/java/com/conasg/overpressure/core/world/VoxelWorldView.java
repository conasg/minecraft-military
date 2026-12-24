package com.conasg.overpressure.core.world;

/**
 * Read-only 3D voxel query seam separating {@code :core} solvers from Minecraft chunk storage.
 * On the server, an implementation backed by {@code SubChunkSnapshot} arrays allows off-thread solving.
 */
public interface VoxelWorldView {

    VoxelMaterial get(int x, int y, int z);

    boolean isLoaded(int x, int y, int z);

    int minY();

    int maxY();

    /**
     * Fast coarse-section skip hint for fragile-block sweeps (maps directly to
     * {@code LevelChunkSection.maybeHas(isFragile)} in Minecraft).
     */
    default boolean sectionMaybeHasFragile(int chunkX, int sectionY, int chunkZ) {
        return true;
    }

    /** Whether this section may hold anything a shockwave can break, whether glass or a wall. */
    default boolean sectionMaybeBreaks(int chunkX, int sectionY, int chunkZ) {
        return true;
    }

    /**
     * Fast coarse-section skip hint for prompt thermal-ignition sweeps (maps directly to
     * {@code LevelChunkSection.maybeHas(isFlammable)} in Minecraft).
     */
    default boolean sectionMaybeHasFlammable(int chunkX, int sectionY, int chunkZ) {
        return true;
    }

    /**
     * Smooth attenuation factor in {@code [0..1]} near unloaded chunk boundaries so outer blast
     * effects feather organically instead of stopping along a square chunk wall when a large blast
     * reaches the server's loaded-chunk edge. Default {@code 1.0} for unbounded/synthetic worlds.
     */
    default double loadedBoundaryFeather(int x, int z) {
        return 1.0;
    }
}
