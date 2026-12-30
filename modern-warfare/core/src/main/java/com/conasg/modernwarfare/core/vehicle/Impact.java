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
    /** How fast a plane may come down on its belly, and with its nose or a wing well down. Blocks per second. */
    private static final double FLAT = VehicleDamage.HARMLESS_JOLT + PLANE_BREAKS;
    private static final double STEEP = 8;

    private Impact() {
    }

    /**
     * Its hull meeting something solid.
     *
     * @param at     where, in the world
     * @param normal which way that pushes it
     * @param speed  how fast the part that struck came at that side, blocks per second
     * @param whole  how fast the middle of the vehicle did
     */
    public record Strike(Vec3 at, Vec3 normal, double speed, double whole) {

        /** The change of speed that would have stopped it dead. */
        public Vec3 stop() {
            return normal.scale(speed);
        }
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
     * Whether an aircraft that runs into something is done for. A plane may slide in on its belly, but not on its nose.
     *
     * @param was how it was flying just before
     */
    public static boolean isFatal(VehicleSpec spec, Strike strike, VehicleState was) {
        if (spec.wing().isEmpty()) {
            return strike.whole() > VehicleDamage.HARMLESS_JOLT + OTHERS_BREAK;
        }
        if (strike.normal().y() < 0.5) {
            return strike.speed() > FLAT;
        }
        double tilt = Math.toDegrees(Math.acos(Math.clamp(was.up().dot(strike.normal()), -1, 1)));
        double steep = Math.clamp((tilt - 8) / 10, 0, 1);
        return strike.speed() > FLAT + (STEEP - FLAT) * steep;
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
