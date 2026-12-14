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

    /**
     * Fast coarse-section skip hint for prompt thermal-ignition sweeps (maps directly to
     * {@code LevelChunkSection.maybeHas(isFlammable)} in Minecraft).
     */
    default boolean sectionMaybeHasFlammable(int chunkX, int sectionY, int chunkZ) {
        return true;
    }
}
