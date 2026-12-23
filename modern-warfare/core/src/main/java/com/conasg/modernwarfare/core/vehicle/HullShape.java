package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/** The space a vehicle fills, turned with it. */
public final class HullShape {

    private static final double STEP_UP = 0.6;

    private HullShape() {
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
}
