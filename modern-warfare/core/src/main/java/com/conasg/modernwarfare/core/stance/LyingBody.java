package com.conasg.modernwarfare.core.stance;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.Box;

/**
 * Where somebody is who lies on their belly. The game only knows a small box round their middle, and bullets would go
 * through their legs. In the space of this class they lie along +Z with their head in front, on the ground at y 0.
 */
public final class LyingBody {

    private static final Box TRUNK = new Box(-0.3, 0, -1.0, 0.3, 0.42, 0.5);
    private static final Box HEAD = new Box(-0.25, 0.08, 0.4, 0.25, 0.68, 0.95);
    /** Behind this they are all legs and back. */
    private static final double NECK = 0.4;
    /** How far any of it is from their middle, in blocks. */
    public static final double REACH = 1.05;

    private LyingBody() {
    }

    /**
     * What share of the way from one point to another something meets them, or infinity if it passes.
     *
     * @param at  their middle, on the ground
     * @param yaw where their head points, in the game's degrees
     */
    public static double struck(Vec3 at, double yaw, Vec3 from, Vec3 to) {
        Vec3 start = local(at, yaw, from);
        Vec3 way = local(at, yaw, to).sub(start);
        return Math.min(TRUNK.enteredAt(start, way), HEAD.enteredAt(start, way));
    }

    /** Whether a place on them is on the head. */
    public static boolean isHead(Vec3 at, double yaw, Vec3 where) {
        return local(at, yaw, where).z() >= NECK;
    }

    private static Vec3 local(Vec3 at, double yaw, Vec3 p) {
        double x = p.x() - at.x();
        double z = p.z() - at.z();
        double sin = Math.sin(Math.toRadians(yaw));
        double cos = Math.cos(Math.toRadians(yaw));
        return new Vec3(x * cos + z * sin, p.y() - at.y(), z * cos - x * sin);
    }
}
