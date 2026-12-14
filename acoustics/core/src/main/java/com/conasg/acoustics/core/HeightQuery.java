package com.conasg.acoustics.core;

/**
 * Pure-Java heightmap probe abstraction for {@link TerrainReflectorMap}.
 *
 * <p>Implementations backed by Minecraft levels MUST check chunk residency first (e.g.
 * {@code level.hasChunk(blockX >> 4, blockZ >> 4)}) and return {@link #UNLOADED} for any
 * non-resident chunk so terrain reflection scanning NEVER forces chunk generation or loading.
 */
@FunctionalInterface
public interface HeightQuery {

    /** Sentinel value indicating the queried column lies in an unloaded chunk. */
    int UNLOADED = Integer.MIN_VALUE;

    /**
     * Returns the surface block height {@code Y} at world coordinates {@code (blockX, blockZ)},
     * or {@link #UNLOADED} if that column is not currently loaded.
     */
    int sampleHeight(int blockX, int blockZ);

    /**
     * Optional material acoustic reflectivity probe at a detected reflector point {@code (x, y, z)}.
     * Returns a value in {@code [0.1, 1.0]} (e.g. stone/cliff ~0.85, dirt/grass ~0.55, snow/leaves ~0.25).
     */
    @FunctionalInterface
    interface ReflectivityQuery {
        double sampleReflectivity(int blockX, int blockY, int blockZ);
    }
}
