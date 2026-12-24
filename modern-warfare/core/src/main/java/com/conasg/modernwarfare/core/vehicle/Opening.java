package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * A hole in a vehicle.
 *
 * @param box  where it is, with the turret facing forwards
 * @param spec whose it is
 * @param turn how far the turret has turned it, in degrees. 0 for a hole in the hull
 */
public record Opening(Box box, VehicleSpec spec, double turn) {

    private static final double EDGE = 0.06;

    /** Whether a straight line between two places goes through it. */
    boolean isBetween(Vec3 from, Vec3 at) {
        Vec3 start = spec.unswung(from, turn);
        return box.grow(EDGE).enteredAt(start, spec.unswung(at, turn).sub(start)) <= 1;
    }

    Vec3 middle() {
        return turn == 0 ? box.middle() : spec.turret().orElseThrow().swing(box.middle(), turn);
    }

    /** The largest of its sides. */
    double area() {
        double x = box.maxX() - box.minX();
        double y = box.maxY() - box.minY();
        double z = box.maxZ() - box.minZ();
        return Math.max(x * y, Math.max(y * z, x * z));
    }
}
