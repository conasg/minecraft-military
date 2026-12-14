package com.conasg.modernengineering.core;

import java.util.Collection;
import java.util.UUID;

/**
 * Pure-Java ray-vs-cable-polyline capsule intersection for aiming, cutting, and picking up cables.
 */
public final class CableRaycast {

    private CableRaycast() {
    }

    public record Hit(
            UUID cableId,
            int segmentIndex,
            Vec3d hitPoint,
            double rayDistance
    ) {
    }

    /**
     * Finds the closest cable segment intersected by the ray {@code origin + t * dir}
     * within {@code maxDistance}. {@code hitPadding} widens the cable radius slightly for
     * comfortable crosshair targeting.
     */
    public static Hit raycast(
            Vec3d origin,
            Vec3d direction,
            double maxDistance,
            double hitPadding,
            Collection<CableState> cables
    ) {
        Vec3d dir = direction.normalized();
        if (dir.lengthSq() < 1.0e-9) {
            return null;
        }
        Vec3d rayEnd = origin.add(dir.scale(maxDistance));
        Aabb rayBounds = new Aabb(
                Math.min(origin.x(), rayEnd.x()) - 0.5,
                Math.min(origin.y(), rayEnd.y()) - 0.5,
                Math.min(origin.z(), rayEnd.z()) - 0.5,
                Math.max(origin.x(), rayEnd.x()) + 0.5,
                Math.max(origin.y(), rayEnd.y()) + 0.5,
                Math.max(origin.z(), rayEnd.z()) + 0.5
        );

        Hit best = null;
        for (CableState cable : cables) {
            double hitRadius = cable.spec().radius() + hitPadding;
            if (!cable.bounds(hitRadius).intersects(rayBounds)) {
                continue;
            }
            Vec3d[] nodes = cable.nodes();
            double hitRadiusSq = hitRadius * hitRadius;
            for (int i = 0; i < nodes.length - 1; i++) {
                ClosestSegResult closest = closestPointsBetweenSegments(origin, rayEnd, nodes[i], nodes[i + 1]);
                if (closest.distSq <= hitRadiusSq) {
                    double rayDist = closest.tRay * maxDistance;
                    if (best == null || rayDist < best.rayDistance()) {
                        best = new Hit(cable.id(), i, closest.pointOnSeg, rayDist);
                    }
                }
            }
        }
        return best;
    }

    private record ClosestSegResult(double tRay, Vec3d pointOnSeg, double distSq) {
    }

    /** Exact closest points between line segment P(s) = p1 + s*(p2-p1) and Q(t) = q1 + t*(q2-q1). */
    private static ClosestSegResult closestPointsBetweenSegments(Vec3d p1, Vec3d p2, Vec3d q1, Vec3d q2) {
        Vec3d d1 = p2.sub(p1);
        Vec3d d2 = q2.sub(q1);
        Vec3d r = p1.sub(q1);
        double a = d1.dot(d1);
        double e = d2.dot(d2);
        double f = d2.dot(r);

        double s, t;
        if (a <= 1.0e-12 && e <= 1.0e-12) {
            return new ClosestSegResult(0.0, q1, p1.distanceToSq(q1));
        }
        if (a <= 1.0e-12) {
            s = 0.0;
            t = clamp01(f / e);
        } else {
            double c = d1.dot(r);
            if (e <= 1.0e-12) {
                t = 0.0;
                s = clamp01(-c / a);
            } else {
                double b = d1.dot(d2);
                double denom = a * e - b * b;
                if (denom != 0.0) {
                    s = clamp01((b * f - c * e) / denom);
                } else {
                    s = 0.0;
                }
                t = (b * s + f) / e;
                if (t < 0.0) {
                    t = 0.0;
                    s = clamp01(-c / a);
                } else if (t > 1.0) {
                    t = 1.0;
                    s = clamp01((b - c) / a);
                }
            }
        }
        Vec3d c1 = p1.add(d1.scale(s));
        Vec3d c2 = q1.add(d2.scale(t));
        return new ClosestSegResult(s, c2, c1.distanceToSq(c2));
    }

    private static double clamp01(double v) {
        return Math.max(0.0, Math.min(1.0, v));
    }
}
