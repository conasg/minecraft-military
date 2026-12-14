package com.conasg.overpressure.core.math;

/** Immutable integer voxel coordinate. */
public record BlockCoord(int x, int y, int z) {

    public Vec3 center() {
        return new Vec3(x + 0.5, y + 0.5, z + 0.5);
    }

    public double distanceTo(Vec3 point) {
        double dx = (x + 0.5) - point.x();
        double dy = (y + 0.5) - point.y();
        double dz = (z + 0.5) - point.z();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public int chunkX() {
        return x >> 4;
    }

    public int chunkZ() {
        return z >> 4;
    }

    public int sectionY() {
        return y >> 4;
    }

    public BlockCoord offset(int dx, int dy, int dz) {
        return new BlockCoord(x + dx, y + dy, z + dz);
    }
}
