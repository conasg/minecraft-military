package com.conasg.modernengineering.core;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Builds an obstacle-aware initial polyline between two pinned endpoints and settles it
 * into static equilibrium via {@link CableSolver} using a single lazy {@link VoxelCollider.SpatialCache}.
 */
public final class CableInitializer {

    private static final double TARGET_SEGMENT_LENGTH = 0.36;
    private static final int MIN_NODES = 5;
    private static final int MAX_NODES = 190;
    private static final double MAX_LIFT_SEARCH = 10.0;
    private static final double MAX_GROUND_DROP = 8.0;

    private CableInitializer() {
    }

    /** Creates and settles a brand-new cable between {@code start} and {@code end}. */
    public static CableState createSettled(
            UUID id,
            CableType type,
            CableEndpoint start,
            CableEndpoint end,
            VoxelCollider collider
    ) {
        return createSettled(id, type, start, end, CableTension.NORMAL, collider);
    }

    /** Creates and settles a brand-new cable with an explicit tension preset. */
    public static CableState createSettled(
            UUID id,
            CableType type,
            CableEndpoint start,
            CableEndpoint end,
            CableTension tension,
            VoxelCollider collider
    ) {
        boolean drape = type.spec().drapeToGround() && tension != CableTension.TAUT;
        return createSettled(id, type, start, end, tension, drape, collider);
    }

    /** Creates and settles a brand-new cable with explicit tension and ground-draping control. */
    public static CableState createSettled(
            UUID id,
            CableType type,
            CableEndpoint start,
            CableEndpoint end,
            CableTension tension,
            boolean drapeToGround,
            VoxelCollider collider
    ) {
        VoxelCollider.SpatialCache cache = collider.newCache();
        CableState state = createInitial(id, type, start, end, tension, drapeToGround, cache);
        CableSolver.settleImmediate(state, cache, 32);
        return state;
    }

    /** Lightweight preview solve suitable for real-time client placement preview (< 0.2 ms). */
    public static CableState createPreview(
            CableType type,
            CableEndpoint start,
            CableEndpoint end,
            VoxelCollider collider
    ) {
        return createPreview(type, start, end, CableTension.NORMAL, collider);
    }

    /** Lightweight preview solve with an explicit tension preset. */
    public static CableState createPreview(
            CableType type,
            CableEndpoint start,
            CableEndpoint end,
            CableTension tension,
            VoxelCollider collider
    ) {
        boolean drape = type.spec().drapeToGround() && tension != CableTension.TAUT;
        return createPreview(type, start, end, tension, drape, collider);
    }

    /** Lightweight preview solve with explicit tension and ground-draping control. */
    public static CableState createPreview(
            CableType type,
            CableEndpoint start,
            CableEndpoint end,
            CableTension tension,
            boolean drapeToGround,
            VoxelCollider collider
    ) {
        VoxelCollider.SpatialCache cache = collider.newCache();
        CableState state = createInitial(new UUID(0L, 0L), type, start, end, tension, drapeToGround, cache);
        CableSolver.settleImmediate(state, cache, 10);
        return state;
    }

    /** Constructs an obstacle-cleared initial polyline and rest length before relaxation. */
    public static CableState createInitial(
            UUID id,
            CableType type,
            CableEndpoint start,
            CableEndpoint end,
            VoxelCollider.SpatialCache cache
    ) {
        return createInitial(id, type, start, end, CableTension.NORMAL, cache);
    }

    /** Constructs an obstacle-cleared initial polyline and rest length with a tension preset. */
    public static CableState createInitial(
            UUID id,
            CableType type,
            CableEndpoint start,
            CableEndpoint end,
            CableTension tension,
            VoxelCollider.SpatialCache cache
    ) {
        boolean drape = type.spec().drapeToGround() && tension != CableTension.TAUT;
        return createInitial(id, type, start, end, tension, drape, cache);
    }

    /** Constructs an obstacle-cleared initial polyline and rest length with explicit tension &amp; ground-draping. */
    public static CableState createInitial(
            UUID id,
            CableType type,
            CableEndpoint start,
            CableEndpoint end,
            CableTension tension,
            boolean drapeToGround,
            VoxelCollider.SpatialCache cache
    ) {
        CableSpec spec = type.spec();
        double slackFactor = tension.effectiveSlackFactor(spec);
        boolean drape = drapeToGround && tension != CableTension.TAUT;
        Vec3d a = start.pinPoint();
        Vec3d b = end.pinPoint();
        double straightDist = a.distanceTo(b);
        double radius = spec.radius();

        int rawSteps = Math.max(4, Math.min(160, (int) Math.ceil(straightDist / 0.38)));
        List<Vec3d> rawPath = new ArrayList<>(rawSteps + 1);
        rawPath.add(a);

        boolean liftedAny = false;
        boolean droppedAny = false;
        for (int i = 1; i < rawSteps; i++) {
            double t = i / (double) rawSteps;
            Vec3d p = a.lerp(b, t);

            BlockCoord ignoreBlock = (i == 1) ? start.anchorBlock()
                    : (i == rawSteps - 1) ? end.anchorBlock() : null;

            Double liftedY = liftOutOfSolid(p, radius, ignoreBlock, cache);
            if (liftedY != null) {
                p = new Vec3d(p.x(), liftedY, p.z());
                liftedAny = true;
            } else if (drape) {
                Double groundY = findGroundBelow(p, radius, MAX_GROUND_DROP, ignoreBlock, cache);
                if (groundY != null) {
                    p = new Vec3d(p.x(), groundY, p.z());
                    droppedAny = true;
                }
            }
            rawPath.add(p);
        }
        rawPath.add(b);

        double rawArcLen = pathLength(rawPath);
        int nodeCount = clampInt((int) Math.ceil(rawArcLen / TARGET_SEGMENT_LENGTH) + 1, MIN_NODES, MAX_NODES);
        Vec3d[] resampled = resampleUniform(rawPath, nodeCount);

        double restLength;
        if (drape && droppedAny) {
            double extra = tension == CableTension.SLACK ? 1.035 : 1.012;
            restLength = Math.max(rawArcLen * extra, straightDist * 1.008);
        } else if (liftedAny) {
            restLength = Math.max(rawArcLen * 1.006, straightDist * slackFactor);
        } else {
            restLength = Math.max(rawArcLen, straightDist * slackFactor);
        }

        if (!liftedAny && !droppedAny && straightDist > 0.5) {
            double excess = Math.max(0.0, (restLength / straightDist) - 1.0);
            double sag = Math.min(2.6, straightDist * Math.sqrt(0.375 * excess));
            for (int i = 1; i < resampled.length - 1; i++) {
                double t = i / (double) (resampled.length - 1);
                double parabola = 4.0 * t * (1.0 - t);
                Vec3d candidate = resampled[i].add(0.0, -sag * parabola, 0.0);
                BlockCoord ignore = (i == 1) ? start.anchorBlock()
                        : (i == resampled.length - 2) ? end.anchorBlock() : null;
                if (!cache.collidesPoint(candidate, radius, ignore)) {
                    resampled[i] = candidate;
                }
            }
        }

        return new CableState(id, type, start, end, restLength, resampled, false);
    }

    private static Double liftOutOfSolid(Vec3d p, double radius, BlockCoord ignoreBlock, VoxelCollider.SpatialCache cache) {
        if (!cache.collidesPoint(p, radius, ignoreBlock)) {
            return null;
        }
        double y = p.y();
        double limit = p.y() + MAX_LIFT_SEARCH;
        List<Aabb> local = new ArrayList<>(8);
        while (y <= limit) {
            Vec3d probe = new Vec3d(p.x(), y, p.z());
            cache.collectLocal(probe, radius, ignoreBlock, local);
            double highestMaxY = Double.NEGATIVE_INFINITY;
            for (Aabb box : local) {
                if (probe.x() > box.minX() - radius && probe.x() < box.maxX() + radius
                        && probe.z() > box.minZ() - radius && probe.z() < box.maxZ() + radius
                        && y > box.minY() - radius && y < box.maxY() + radius) {
                    if (box.maxY() > highestMaxY) {
                        highestMaxY = box.maxY();
                    }
                }
            }
            if (highestMaxY == Double.NEGATIVE_INFINITY) {
                return y;
            }
            y = highestMaxY + radius + 0.015;
        }
        return y;
    }

    private static Double findGroundBelow(Vec3d p, double radius, double maxDrop,
                                          BlockCoord ignoreBlock, VoxelCollider.SpatialCache cache) {
        int bx = p.floorX();
        int bz = p.floorZ();
        int startY = p.floorY();
        int minBlockY = (int) Math.floor(p.y() - maxDrop);

        double bestTop = Double.NEGATIVE_INFINITY;
        double minY = p.y() - maxDrop;

        for (int by = startY; by >= minBlockY; by--) {
            if (ignoreBlock != null && bx == ignoreBlock.x() && by == ignoreBlock.y() && bz == ignoreBlock.z()) {
                continue;
            }
            Aabb[] boxes = cache.atBlock(bx, by, bz);
            for (Aabb box : boxes) {
                if (p.x() > box.minX() - radius && p.x() < box.maxX() + radius
                        && p.z() > box.minZ() - radius && p.z() < box.maxZ() + radius) {
                    double top = box.maxY() + radius + 0.005;
                    if (top <= p.y() + 0.05 && top >= minY && top > bestTop) {
                        bestTop = top;
                    }
                }
            }
            if (bestTop > Double.NEGATIVE_INFINITY) {
                return bestTop;
            }
        }
        return null;
    }

    private static double pathLength(List<Vec3d> path) {
        double len = 0.0;
        for (int i = 0; i < path.size() - 1; i++) {
            len += path.get(i).distanceTo(path.get(i + 1));
        }
        return len;
    }

    private static Vec3d[] resampleUniform(List<Vec3d> path, int count) {
        Vec3d[] out = new Vec3d[count];
        out[0] = path.get(0);
        out[count - 1] = path.get(path.size() - 1);
        double total = pathLength(path);
        if (total < 1.0e-6) {
            for (int i = 1; i < count - 1; i++) {
                out[i] = out[0].lerp(out[count - 1], i / (double) (count - 1));
            }
            return out;
        }
        double step = total / (count - 1);
        int seg = 0;
        double segStartDist = 0.0;
        double segLen = path.get(0).distanceTo(path.get(1));

        for (int i = 1; i < count - 1; i++) {
            double target = i * step;
            while (seg < path.size() - 2 && segStartDist + segLen < target) {
                segStartDist += segLen;
                seg++;
                segLen = path.get(seg).distanceTo(path.get(seg + 1));
            }
            double localT = segLen > 1.0e-9 ? (target - segStartDist) / segLen : 0.0;
            localT = Math.max(0.0, Math.min(1.0, localT));
            out[i] = path.get(seg).lerp(path.get(seg + 1), localT);
        }
        return out;
    }

    private static int clampInt(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
