package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/** The space a vehicle fills, turned with it. */
public final class HullShape {

    private static final double STEP_UP = 0.6;

    private HullShape() {
    }

    /**
     * Where something moving runs into the hull.
     *
     * @param share how much of its move it makes first, from 0 to 1
     * @param out   away from the side it hit, in world space
     */
    public record Hit(double share, Vec3 out) {
    }

    /** Whether something this wide and tall, standing at {@code feet}, is touching the hull. */
    public static boolean touches(VehicleSpec spec, VehicleState state, Vec3 feet, double radius, double height) {
        return !clear(spec, state, feet, radius, height).equals(Vec3.ZERO);
    }

    /** The shortest way for it to get clear, in world space. Zero if it is not touching. */
    public static Vec3 clear(VehicleSpec spec, VehicleState state, Vec3 feet, double radius, double height) {
        Vec3 at = state.toLocal(feet);
        for (Box box : spec.hull()) {
            Box b = new Box(box.minX() - radius, box.minY() - height, box.minZ() - radius,
                    box.maxX() + radius, box.maxY(), box.maxZ() + radius);
            if (!b.contains(at)) {
                continue;
            }
            double up = box.maxY() - at.y();
            if (up < STEP_UP) {
                return state.rotation().rotate(new Vec3(0, up, 0));
            }
            double left = b.maxX() - at.x();
            double right = at.x() - b.minX();
            double front = b.maxZ() - at.z();
            double back = at.z() - b.minZ();
            Vec3 sideways = left < right ? new Vec3(left, 0, 0) : new Vec3(-right, 0, 0);
            Vec3 lengthways = front < back ? new Vec3(0, 0, front) : new Vec3(0, 0, -back);
            return state.rotation().rotate(
                    sideways.lengthSq() < lengthways.lengthSq() ? sideways : lengthways);
        }
        return Vec3.ZERO;
    }

    /** The first side of the hull met on the way from {@code feet}, or null. Being inside already does not count. */
    public static Hit sweep(VehicleSpec spec, VehicleState state, Vec3 feet, Vec3 move, double radius, double height) {
        Vec3 at = state.toLocal(feet);
        Vec3 way = state.rotation().inverse().rotate(move);
        Hit first = null;
        for (Box box : spec.hull()) {
            Box b = new Box(box.minX() - radius, box.minY() - height, box.minZ() - radius,
                    box.maxX() + radius, box.maxY(), box.maxZ() + radius);
            double share = b.contains(at) ? Double.POSITIVE_INFINITY : b.enteredAt(at, way);
            if (share > 1 || (first != null && share >= first.share())) {
                continue;
            }
            Vec3 out = b.sideAt(at.add(way.scale(share)));
            if (out.dot(way) < 0) {
                first = new Hit(share, state.rotation().rotate(out));
            }
        }
        return first;
    }
}
