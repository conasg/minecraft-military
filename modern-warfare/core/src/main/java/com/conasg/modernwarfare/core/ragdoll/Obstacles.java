package com.conasg.modernwarfare.core.ragdoll;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.Box;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.vehicle.WheelSpec;
import java.util.List;

/**
 * What a falling body can hit.
 *
 * @param blocks every solid shape nearby
 * @param movers vehicles
 * @param water  height of the water here, or negative infinity
 */
public record Obstacles(List<Box> blocks, List<Mover> movers, double water) {

    public static final double DRY = Double.NEGATIVE_INFINITY;
    /** How far below a place somebody would still look for the floor, and how far above it a step may be. */
    private static final double DEEP = 1.2;
    private static final double STEP = 0.55;

    public Obstacles(List<Box> blocks) {
        this(blocks, List.of(), DRY);
    }

    /** A vehicle as it is now. */
    public record Mover(VehicleSpec spec, VehicleState state) {

        /** Where it will be a little later. */
        VehicleState after(double seconds) {
            Quat turned = state.rotation().spun(state.spin(), seconds);
            return new VehicleState(state.position().add(state.velocity().scale(seconds)), turned, state.velocity(), state.spin(), state.steer(), state.throttle());
        }

        /** How fast the part of its surface at a place moves. A wheel that rolls stands still where it touches the ground. */
        static Vec3 surface(VehicleState s, Vec3 at, WheelSpec wheel) {
            Vec3 along = s.velocity().add(s.spin().cross(at.sub(s.position())));
            if (wheel == null) {
                return along;
            }
            Vec3 rolls = s.rotation().rotate(new Vec3(1, 0, 0)).scale(s.forwardSpeed() / wheel.radius());
            return along.add(rolls.cross(at.sub(s.toWorld(wheel.hub()))));
        }
    }

    /** The floor under a place, or NaN if there is none within reach. */
    public double floor(double x, double z, double near) {
        double best = Double.NaN;
        for (Box b : blocks) {
            if (x > b.minX() - 0.02 && x < b.maxX() + 0.02 && z > b.minZ() - 0.02 && z < b.maxZ() + 0.02
                    && b.maxY() <= near + STEP && b.maxY() >= near - DEEP && !(b.maxY() <= best)) {
                best = b.maxY();
            }
        }
        return best;
    }

    /** Whether there is room for somebody this tall with their feet here. */
    public boolean hasRoom(Vec3 feet, double radius, double height) {
        Box body = new Box(feet.x() - radius, feet.y() + 0.01, feet.z() - radius, feet.x() + radius, feet.y() + height, feet.z() + radius);
        for (Box b : blocks) {
            if (b.overlaps(body)) {
                return false;
            }
        }
        return true;
    }
}
