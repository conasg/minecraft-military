package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.List;

/**
 * What makes a vehicle a helicopter.
 *
 * @param hub        the middle of the main rotor, in the vehicle's space. With two of those, the one in front
 * @param radius     of the main rotor
 * @param tail       the middle of the tail rotor, which spins about the X axis. With two main rotors, the middle of the one behind
 * @param tailRadius of the tail rotor
 * @param sideways   top speed sideways and backwards, blocks per second. Forwards it is the engine's
 * @param climb      how fast it goes up and down when asked
 * @param turning    how fast it turns on the spot, radians per second
 * @param lean       the most it tips to speed up or stop, radians
 * @param lift       the most the rotor can lift, as a share of its weight
 * @param spinUp     seconds until the rotor turns fast enough to fly
 * @param turns      turns of the main rotor per second
 * @param blades     on each main rotor
 * @param tandem     whether it has two main rotors, one behind the other. They turn against each other, so it needs none at the tail
 */
public record RotorSpec(Vec3 hub, double radius, Vec3 tail, double tailRadius, double sideways, double climb,
                        double turning, double lean, double lift, double spinUp, double turns, int blades, boolean tandem) {

    /** Half the height of the space the blades sweep. */
    private static final double THICK = 0.25;

    /** One with a single main rotor of four blades, and a small one at its tail. */
    public RotorSpec(Vec3 hub, double radius, Vec3 tail, double tailRadius, double sideways, double climb,
                     double turning, double lean, double lift, double spinUp, double turns) {
        this(hub, radius, tail, tailRadius, sideways, climb, turning, lean, lift, spinUp, turns, 4, false);
    }

    /** The middle of each rotor that carries it. */
    public List<Vec3> hubs() {
        return tandem ? List.of(hub, tail) : List.of(hub);
    }

    /** Whether a rotor that carries it reaches a place in the world, give or take. */
    public boolean mainReaches(VehicleState state, Vec3 at, double give) {
        Vec3 local = state.toLocal(at);
        return reaches(local.sub(hub), give) || (tandem && reaches(local.sub(tail), give));
    }

    private boolean reaches(Vec3 fromHub, double give) {
        return Math.abs(fromHub.y()) < THICK + give && Math.hypot(fromHub.x(), fromHub.z()) < radius + give;
    }

    public boolean tailReaches(VehicleState state, Vec3 at, double give) {
        Vec3 local = state.toLocal(at).sub(tail);
        return !tandem && Math.abs(local.x()) < THICK + give && Math.hypot(local.y(), local.z()) < tailRadius + give;
    }
}
