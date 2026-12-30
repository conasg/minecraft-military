package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * How hard something struck a vehicle, told from its speed before and after. A plane is so long that when its nose or
 * tail strikes, it turns about that end and its middle hardly slows down. What counts for it is how fast it came at
 * whatever is in its way.
 */
public final class Impact {

    /** Nothing but a blow changes the speed of a plane this much in a tick, however hard it turns. Blocks per second. */
    private static final double BLOW = 5;
    /** The hardest blow an aircraft survives, as {@link VehicleDamage#jolt} counts it. */
    private static final double PLANE_BREAKS = 5;
    private static final double OTHERS_BREAK = 11;

    private Impact() {
    }

    /**
     * The change of speed that says how bad it was, in the world.
     *
     * @param before how fast it was going a tick ago
     * @param change how much its speed has changed since
     */
    public static Vec3 felt(VehicleSpec spec, Vec3 before, Vec3 change) {
        double size = change.length();
        if (spec.wing().isEmpty() || size < BLOW) {
            return change;
        }
        double x = Math.abs(change.x());
        double y = Math.abs(change.y());
        double z = Math.abs(change.z());
        // The sides of blocks face along the axes, so the largest part of the change says which side it met
        double came = y >= x && y >= z ? -before.y() * Math.signum(change.y())
                : x >= z ? -before.x() * Math.signum(change.x()) : -before.z() * Math.signum(change.z());
        return change.scale(Math.max(size, came) / size);
    }

    /**
     * Whether a blow is the end of an aircraft.
     *
     * @param water whether it came down on water, which gives way
     */
    public static boolean smashes(VehicleSpec spec, double hard, boolean water) {
        return hard > (spec.wing().isPresent() && !water ? PLANE_BREAKS : OTHERS_BREAK);
    }
}
