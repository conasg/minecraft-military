package com.conasg.modernwarfare.core.math;

/** Pure geometry helpers. No state. */
public final class Geometry {

    private Geometry() {
    }

    /** Closest point on segment {@code a→b} to {@code p}, with its distance and the
     * parameter {@code t ∈ [0,1]} along the segment. */
    public record Closest(Vec3 point, double distance, double t) {
    }

    /**
     * Closest approach of point {@code p} to the segment {@code a→b}.
     *
     * <p>This is the swept hit test: each substep produces a short segment of travel,
     * and a target within the hit radius of that segment counts as struck — so a fast
     * mover can't tunnel past a target between integration steps.
     */
    public static Closest closestPointOnSegment(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.sub(a);
        double abLenSq = ab.lengthSq();
        double t = abLenSq < 1e-12 ? 0.0 : Vec3.clamp(p.sub(a).dot(ab) / abLenSq, 0.0, 1.0);
        Vec3 closest = a.add(ab.scale(t));
        return new Closest(closest, closest.distance(p), t);
    }

    /**
     * Horizontal miss distance of the ballistic continuation of ({@code from}, {@code vel}) when
     * it falls to the target's height. This is the proximity-fuze judgement: a burst's payload
     * carries forward, so the footprint — not the airframe position at fuzing — decides the hit.
     */
    public static double projectedHorizontalMiss(Vec3 from, Vec3 vel, Vec3 target) {
        double drop = from.y() - target.y();
        if (vel.y() >= -1e-6 || drop <= 0) {
            return Math.hypot(from.x() - target.x(), from.z() - target.z());
        }
        double t = drop / -vel.y();
        return Math.hypot(from.x() + vel.x() * t - target.x(), from.z() + vel.z() * t - target.z());
    }
}
