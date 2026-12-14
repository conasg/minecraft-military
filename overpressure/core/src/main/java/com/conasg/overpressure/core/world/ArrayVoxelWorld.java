package com.conasg.overpressure.core.world;

import java.util.Arrays;

/**
 * Fast bounded 3D array voxel world for pure-Java tests (bunkers, trenches, glass facades,
 * soil vs. stone crater benchmarks, and gas-sinking verification).
 */
public final class ArrayVoxelWorld implements VoxelWorldView {

    private final int minX, minY, minZ;
    private final int sizeX, sizeY, sizeZ;
    private final VoxelMaterial[] cells;

    public ArrayVoxelWorld(int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ) {
        this.minX = minX;
        this.minY = minY;
        this.minZ = minZ;
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.cells = new VoxelMaterial[sizeX * sizeY * sizeZ];
        Arrays.fill(this.cells, VoxelMaterial.AIR);
    }

    public void set(int x, int y, int z, VoxelMaterial mat) {
        int idx = index(x, y, z);
        if (idx >= 0) {
            cells[idx] = mat;
        }
    }

    public void fill(int x0, int y0, int z0, int x1, int y1, int z1, VoxelMaterial mat) {
        for (int y = y0; y <= y1; y++) {
            for (int z = z0; z <= z1; z++) {
                for (int x = x0; x <= x1; x++) {
                    set(x, y, z, mat);
                }
            }
        }
    }

    /** Builds a hollow sealed box (e.g., a concrete bunker) with walls of thickness 1. */
    public void buildHollowBox(int x0, int y0, int z0, int x1, int y1, int z1, VoxelMaterial wall) {
        fill(x0, y0, z0, x1, y1, z1, wall);
        fill(x0 + 1, y0 + 1, z0 + 1, x1 - 1, y1 - 1, z1 - 1, VoxelMaterial.AIR);
    }

    @Override
    public VoxelMaterial get(int x, int y, int z) {
        int idx = index(x, y, z);
        return idx >= 0 ? cells[idx] : VoxelMaterial.AIR;
    }

    @Override
    public boolean isLoaded(int x, int y, int z) {
        return index(x, y, z) >= 0;
    }

    @Override
    public int minY() {
        return minY;
    }

    @Override
    public int maxY() {
        return minY + sizeY - 1;
    }

    private int index(int x, int y, int z) {
        int lx = x - minX;
        int ly = y - minY;
        int lz = z - minZ;
        if (lx < 0 || lx >= sizeX || ly < 0 || ly >= sizeY || lz < 0 || lz >= sizeZ) {
            return -1;
        }
        return (ly * sizeZ + lz) * sizeX + lx;
    }
}
