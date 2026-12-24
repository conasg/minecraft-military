package com.conasg.modernwarfare.core.drone;

/**
 * When a strike drone's charge goes off by itself. It fires on any hard hit from any side, or on touching
 * someone, but never close to its own pilot. Landings and small bumps are too gentle to set it off.
 */
public final class ImpactFuze {

    /** The charge is safe until the drone has flown this far from its pilot, and again on the way home. */
    public static final double ARMING_DISTANCE = 10.0;
    /** Speed lost against a block or vehicle that fires the charge (blocks/s). */
    public static final double HARD_HIT = 6.0;
    /** Slower than this against a living target is a nudge. A straight-down approach is just above it. */
    public static final double BODY_HIT = 1.2;

    /** Two drones flying into each other faster than this do not come out of it. */
    public static final double DRONE_HIT = 2.5;
    /** Pressure of a nearby explosion that destroys a drone, kPa. */
    public static final double BLAST_KPA = 40.0;

    private ImpactFuze() {
    }

    public static boolean armsAt(double distanceFromPilot) {
        return distanceFromPilot >= ARMING_DISTANCE;
    }

    public static boolean firesOnHit(double impactSpeed) {
        return impactSpeed >= HARD_HIT;
    }

    /** @param closingSpeed how fast the drone is moving towards what it touched */
    public static boolean firesOnContact(double closingSpeed, boolean living) {
        return closingSpeed >= (living ? BODY_HIT : HARD_HIT);
    }
}
