package com.conasg.modernengineering.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Abstracts world collision geometry on a per-voxel basis so {@code :core} only queries blocks
 * that cable nodes actually visit (O(1) per node via {@link SpatialCache}) rather than scanning
 * thousands of empty air blocks in a bounding box.
 */
@FunctionalInterface
public interface VoxelCollider {

    /** Appends all solid collision AABBs contained in voxel {@code (bx, by, bz)} to {@code sink}. */
    void collectBlockColliders(int bx, int by, int bz, Consumer<Aabb> sink);

    /** Creates a per-solve / per-tick memoized spatial cache backed by this collider. */
    default SpatialCache newCache() {
        return new SpatialCache(this);
    }

    /**
     * Lazily queries each integer voxel coordinate at most once and caches its AABBs in a flat
     * hash map, giving O(1) local neighborhood lookups for vertex and segment collision.
     */
    final class SpatialCache {
        private static final Aabb[] EMPTY = new Aabb[0];

        private final VoxelCollider backing;
        private final Map<Long, Aabb[]> cache = new HashMap<>(128);
        private final List<Aabb> scratch = new ArrayList<>(4);

        SpatialCache(VoxelCollider backing) {
            this.backing = backing;
        }

        public Aabb[] atBlock(int bx, int by, int bz) {
            long key = pack(bx, by, bz);
            Aabb[] existing = cache.get(key);
            if (existing != null) {
                return existing;
            }
            scratch.clear();
            backing.collectBlockColliders(bx, by, bz, scratch::add);
            Aabb[] boxes = scratch.isEmpty() ? EMPTY : scratch.toArray(Aabb[]::new);
            cache.put(key, boxes);
            return boxes;
        }

        /**
         * Collects only the solid AABBs overlapping {@code p +/- radius} (typically 0 to 4 boxes!),
         * optionally skipping a specific anchor block so the cable never kinks against its own mount.
         */
        public void collectLocal(Vec3d p, double radius, BlockCoord ignoreBlock, List<Aabb> out) {
            out.clear();
            int minX = (int) Math.floor(p.x() - radius);
            int maxX = (int) Math.floor(p.x() + radius);
            int minY = (int) Math.floor(p.y() - radius);
            int maxY = (int) Math.floor(p.y() + radius);
            int minZ = (int) Math.floor(p.z() - radius);
            int maxZ = (int) Math.floor(p.z() + radius);

            for (int bx = minX; bx <= maxX; bx++) {
                for (int by = minY; by <= maxY; by++) {
                    for (int bz = minZ; bz <= maxZ; bz++) {
                        if (ignoreBlock != null
                                && bx == ignoreBlock.x()
                                && by == ignoreBlock.y()
                                && bz == ignoreBlock.z()) {
                            continue;
                        }
                        Aabb[] boxes = atBlock(bx, by, bz);
                        for (Aabb box : boxes) {
                            out.add(box);
                        }
                    }
                }
            }
        }

        /** Collects all solid AABBs overlapping segment [a, b] expanded by {@code radius}. */
        public void collectSegmentLocal(Vec3d a, Vec3d b, double radius, BlockCoord ignoreA, BlockCoord ignoreB, List<Aabb> out) {
            out.clear();
            int minX = (int) Math.floor(Math.min(a.x(), b.x()) - radius);
            int maxX = (int) Math.floor(Math.max(a.x(), b.x()) + radius);
            int minY = (int) Math.floor(Math.min(a.y(), b.y()) - radius);
            int maxY = (int) Math.floor(Math.max(a.y(), b.y()) + radius);
            int minZ = (int) Math.floor(Math.min(a.z(), b.z()) - radius);
            int maxZ = (int) Math.floor(Math.max(a.z(), b.z()) + radius);

            for (int bx = minX; bx <= maxX; bx++) {
                for (int by = minY; by <= maxY; by++) {
                    for (int bz = minZ; bz <= maxZ; bz++) {
                        if ((ignoreA != null && bx == ignoreA.x() && by == ignoreA.y() && bz == ignoreA.z())
                                || (ignoreB != null && bx == ignoreB.x() && by == ignoreB.y() && bz == ignoreB.z())) {
                            continue;
                        }
                        Aabb[] boxes = atBlock(bx, by, bz);
                        for (Aabb box : boxes) {
                            out.add(box);
                        }
                    }
                }
            }
        }

        public boolean collidesPoint(Vec3d p, double radius, BlockCoord ignoreBlock) {
            int minX = (int) Math.floor(p.x() - radius);
            int maxX = (int) Math.floor(p.x() + radius);
            int minY = (int) Math.floor(p.y() - radius);
            int maxY = (int) Math.floor(p.y() + radius);
            int minZ = (int) Math.floor(p.z() - radius);
            int maxZ = (int) Math.floor(p.z() + radius);

            for (int bx = minX; bx <= maxX; bx++) {
                for (int by = minY; by <= maxY; by++) {
                    for (int bz = minZ; bz <= maxZ; bz++) {
                        if (ignoreBlock != null
                                && bx == ignoreBlock.x()
                                && by == ignoreBlock.y()
                                && bz == ignoreBlock.z()) {
                            continue;
                        }
                        Aabb[] boxes = atBlock(bx, by, bz);
                        for (Aabb box : boxes) {
                            if (p.x() > box.minX() - radius && p.x() < box.maxX() + radius
                                    && p.y() > box.minY() - radius && p.y() < box.maxY() + radius
                                    && p.z() > box.minZ() - radius && p.z() < box.maxZ() + radius) {
                                return true;
                            }
                        }
                    }
                }
            }
            return false;
        }

        private static long pack(int x, int y, int z) {
            return (((long) x & 0x3FFFFFFL) << 38)
                    | (((long) z & 0x3FFFFFFL) << 12)
                    | ((long) y & 0xFFFL);
        }
    }
}
