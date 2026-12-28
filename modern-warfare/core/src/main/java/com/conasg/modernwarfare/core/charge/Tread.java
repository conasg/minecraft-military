package com.conasg.modernwarfare.core.charge;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.TrackSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.vehicle.WheelSpec;

/** Which wheel of a vehicle rolls over a mine. */
public final class Tread {

    /** Half as wide as a tyre and as a track, and how much of a tyre lies flat on the ground. */
    private static final double TYRE = 0.17;
    private static final double SHOE = 0.27;
    private static final double FLAT = 0.12;
    /** A wheel hangs lower than it stands, and on a slope the mine may lie higher or lower. */
    private static final double ABOVE = 0.45;
    private static final double BELOW = 0.30;

    private Tread() {
    }

    /**
     * @param at      where the mine lies, in the world
     * @param seconds how much of the vehicle's last movement to look at, so that a fast one does not skip it
     * @return the wheel, or -1 if none is on it. Between the wheels nothing touches it.
     */
    public static int over(VehicleSpec spec, VehicleState state, Vec3 at, double radius, double seconds) {
        Vec3 mine = state.toLocal(at);
        double moved = state.rotation().inverse().rotate(state.velocity()).z() * seconds;
        TrackSpec track = spec.tracks().orElse(null);
        double half = (track == null ? TYRE : SHOE) + radius * 0.7;
        for (int side = 0; side < (track == null ? 0 : 2); side++) {
            WheelSpec front = spec.wheels().get(side);
            int last = spec.wheels().size() - 2 + side;
            if (Math.abs(mine.x() - front.hub().x()) <= half && isUnder(front, mine)
                    && isAlong(mine.z(), spec.wheels().get(last).hub().z(), front.hub().z(), moved, radius)) {
                return nearest(spec, side, mine.z());
            }
        }
        for (int i = 0; i < (track == null ? spec.wheels().size() : 0); i++) {
            WheelSpec wheel = spec.wheels().get(i);
            if (Math.abs(mine.x() - wheel.hub().x()) <= half && isUnder(wheel, mine)
                    && isAlong(mine.z(), wheel.hub().z(), wheel.hub().z(), moved, radius)) {
                return i;
            }
        }
        return -1;
    }

    private static boolean isUnder(WheelSpec wheel, Vec3 mine) {
        double bottom = wheel.hub().y() - wheel.radius();
        return mine.y() > bottom - BELOW && mine.y() < bottom + ABOVE;
    }

    /** The wheels were {@code moved} further back a moment ago. */
    private static boolean isAlong(double z, double back, double front, double moved, double radius) {
        double reach = radius + FLAT;
        return z >= back - Math.max(0, moved) - reach && z <= front - Math.min(0, moved) + reach;
    }

    private static int nearest(VehicleSpec spec, int side, double z) {
        int best = side;
        for (int i = side; i < spec.wheels().size(); i += 2) {
            if (Math.abs(spec.wheels().get(i).hub().z() - z) < Math.abs(spec.wheels().get(best).hub().z() - z)) {
                best = i;
            }
        }
        return best;
    }
}
