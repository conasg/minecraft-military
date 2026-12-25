package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * What makes a vehicle a helicopter.
 *
 * @param hub        the middle of the main rotor, in the vehicle's space
 * @param radius     of the main rotor
 * @param tail       the middle of the tail rotor, which spins about the X axis
 * @param tailRadius of the tail rotor
 * @param sideways   top speed sideways and backwards, blocks per second. Forwards it is the engine's
 * @param climb      how fast it goes up and down when asked
 * @param turning    how fast it turns on the spot, radians per second
 * @param lean       the most it tips to speed up or stop, radians
 * @param lift       the most the rotor can lift, as a share of its weight
 * @param spinUp     seconds until the rotor turns fast enough to fly
 * @param turns      turns of the main rotor per second
 */
public record RotorSpec(Vec3 hub, double radius, Vec3 tail, double tailRadius, double sideways, double climb,
                        double turning, double lean, double lift, double spinUp, double turns) {

    /** Half the height of the space the blades sweep. */
    private static final double THICK = 0.25;

    /** Whether the main rotor reaches a place in the world, give or take. */
    public boolean mainReaches(VehicleState state, Vec3 at, double give) {
        Vec3 local = state.toLocal(at).sub(hub);
        return Math.abs(local.y()) < THICK + give && Math.hypot(local.x(), local.z()) < radius + give;
    }

    public boolean tailReaches(VehicleState state, Vec3 at, double give) {
        Vec3 local = state.toLocal(at).sub(tail);
        return Math.abs(local.x()) < THICK + give && Math.hypot(local.y(), local.z()) < tailRadius + give;
    }
}
