package com.conasg.modernengineering.core;

/** Pure-Java integer block coordinate (Minecraft-independent counterpart to BlockPos). */
public record BlockCoord(int x, int y, int z) {

    public BlockCoord offset(int dx, int dy, int dz) {
        return new BlockCoord(x + dx, y + dy, z + dz);
    }

    public Vec3d center() {
        return new Vec3d(x + 0.5, y + 0.5, z + 0.5);
    }

    public Aabb unitBox() {
        return new Aabb(x, y, z, x + 1.0, y + 1.0, z + 1.0);
    }
}
