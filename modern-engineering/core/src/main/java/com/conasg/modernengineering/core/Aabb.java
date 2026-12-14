package com.conasg.modernengineering.core;

import java.util.List;

/** Immutable axis-aligned bounding box in world coordinates with point and segment collision helpers. */
public record Aabb(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {

    public Aabb expand(double margin) {
        return new Aabb(
                minX - margin, minY - margin, minZ - margin,
                maxX + margin, maxY + margin, maxZ + margin
        );
    }

    public boolean contains(Vec3d p) {
        return p.x() > minX && p.x() < maxX
                && p.y() > minY && p.y() < maxY
                && p.z() > minZ && p.z() < maxZ;
    }

    public boolean intersects(Aabb other) {
        return maxX > other.minX && minX < other.maxX
                && maxY > other.minY && minY < other.maxY
                && maxZ > other.minZ && minZ < other.maxZ;
    }

    public Vec3d closestPoint(Vec3d p) {
        double cx = clamp(p.x(), minX, maxX);
        double cy = clamp(p.y(), minY, maxY);
        double cz = clamp(p.z(), minZ, maxZ);
        return new Vec3d(cx, cy, cz);
    }

    /**
     * Result of pushing a penetrating point out of an expanded AABB.
     *
     * @param position pushed-out point
     * @param normal   outward face normal
     */
    public record PushResult(Vec3d position, Vec3d normal) {
    }

    /**
     * If {@code p} lies inside this box expanded by {@code radius}, computes the best pushout
     * position to a face. When {@code allBoxes} is non-empty, prefers faces that do not immediately
     * land inside another solid collider — critical when a block is placed directly on top of a
     * cable resting on the ground!
     */
    public PushResult pushOutPoint(Vec3d p, double radius, List<Aabb> allBoxes) {
        double eMinX = minX - radius;
        double eMinY = minY - radius;
        double eMinZ = minZ - radius;
        double eMaxX = maxX + radius;
        double eMaxY = maxY + radius;
        double eMaxZ = maxZ + radius;

        if (p.x() <= eMinX || p.x() >= eMaxX
                || p.y() <= eMinY || p.y() >= eMaxY
                || p.z() <= eMinZ || p.z() >= eMaxZ) {
            return null;
        }

        double dNegX = p.x() - eMinX;
        double dPosX = eMaxX - p.x();
        double dNegY = p.y() - eMinY;
        double dPosY = eMaxY - p.y();
        double dNegZ = p.z() - eMinZ;
        double dPosZ = eMaxZ - p.z();

        // Candidate pushouts for all 6 faces
        double eps = 1.0e-4;
        Vec3d[] candidates = {
                new Vec3d(p.x(), eMaxY + eps, p.z()), // +Y (top)
                new Vec3d(eMinX - eps, p.y(), p.z()), // -X
                new Vec3d(eMaxX + eps, p.y(), p.z()), // +X
                new Vec3d(p.x(), p.y(), eMinZ - eps), // -Z
                new Vec3d(p.x(), p.y(), eMaxZ + eps), // +Z
                new Vec3d(p.x(), eMinY - eps, p.z())  // -Y (bottom)
        };
        Vec3d[] normals = {
                new Vec3d(0, 1, 0),
                new Vec3d(-1, 0, 0),
                new Vec3d(1, 0, 0),
                new Vec3d(0, 0, -1),
                new Vec3d(0, 0, 1),
                new Vec3d(0, -1, 0)
        };
        double[] depths = {dPosY, dNegX, dPosX, dNegZ, dPosZ, dNegY};

        int bestIdx = -1;
        double bestScore = Double.POSITIVE_INFINITY;
        for (int i = 0; i < 6; i++) {
            double score = depths[i];
            // Slight preference against pushing downward through a floor if another face is open
            if (i == 5) {
                score += 0.08;
            }
            // Heavy penalty if the candidate lands inside another solid box
            if (isInsideOther(candidates[i], radius * 0.5, allBoxes)) {
                score += 4.0;
            }
            if (score < bestScore) {
                bestScore = score;
                bestIdx = i;
            }
        }
        return new PushResult(candidates[bestIdx], normals[bestIdx]);
    }

    private boolean isInsideOther(Vec3d p, double margin, List<Aabb> allBoxes) {
        for (Aabb other : allBoxes) {
            if (other == this) {
                continue;
            }
            if (p.x() > other.minX - margin && p.x() < other.maxX + margin
                    && p.y() > other.minY - margin && p.y() < other.maxY + margin
                    && p.z() > other.minZ - margin && p.z() < other.maxZ + margin) {
                return true;
            }
        }
        return false;
    }

    /**
     * Checks if segment [a, b] intersects this AABB expanded by {@code radius}.
     * Returns the parameter t in (0, 1) of deepest penetration (or -1 if no interior penetration).
     */
    public double segmentPenetrationT(Vec3d a, Vec3d b, double radius) {
        double eMinX = minX - radius;
        double eMinY = minY - radius;
        double eMinZ = minZ - radius;
        double eMaxX = maxX + radius;
        double eMaxY = maxY + radius;
        double eMaxZ = maxZ + radius;

        // Slab test for segment [a, b] against expanded AABB
        double tMin = 0.0;
        double tMax = 1.0;

        double dx = b.x() - a.x();
        if (Math.abs(dx) < 1.0e-12) {
            if (a.x() <= eMinX || a.x() >= eMaxX) return -1.0;
        } else {
            double inv = 1.0 / dx;
            double t1 = (eMinX - a.x()) * inv;
            double t2 = (eMaxX - a.x()) * inv;
            if (t1 > t2) { double tmp = t1; t1 = t2; t2 = tmp; }
            tMin = Math.max(tMin, t1);
            tMax = Math.min(tMax, t2);
            if (tMin >= tMax) return -1.0;
        }

        double dy = b.y() - a.y();
        if (Math.abs(dy) < 1.0e-12) {
            if (a.y() <= eMinY || a.y() >= eMaxY) return -1.0;
        } else {
            double inv = 1.0 / dy;
            double t1 = (eMinY - a.y()) * inv;
            double t2 = (eMaxY - a.y()) * inv;
            if (t1 > t2) { double tmp = t1; t1 = t2; t2 = tmp; }
            tMin = Math.max(tMin, t1);
            tMax = Math.min(tMax, t2);
            if (tMin >= tMax) return -1.0;
        }

        double dz = b.z() - a.z();
        if (Math.abs(dz) < 1.0e-12) {
            if (a.z() <= eMinZ || a.z() >= eMaxZ) return -1.0;
        } else {
            double inv = 1.0 / dz;
            double t1 = (eMinZ - a.z()) * inv;
            double t2 = (eMaxZ - a.z()) * inv;
            if (t1 > t2) { double tmp = t1; t1 = t2; t2 = tmp; }
            tMin = Math.max(tMin, t1);
            tMax = Math.min(tMax, t2);
            if (tMin >= tMax) return -1.0;
        }

        // Midpoint of the overlapping interval is deepest inside the box
        return 0.5 * (tMin + tMax);
    }

    public static Aabb fromPoints(Vec3d[] points, double margin) {
        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
        for (Vec3d p : points) {
            if (p.x() < minX) minX = p.x();
            if (p.y() < minY) minY = p.y();
            if (p.z() < minZ) minZ = p.z();
            if (p.x() > maxX) maxX = p.x();
            if (p.y() > maxY) maxY = p.y();
            if (p.z() > maxZ) maxZ = p.z();
        }
        return new Aabb(minX - margin, minY - margin, minZ - margin,
                maxX + margin, maxY + margin, maxZ + margin);
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
