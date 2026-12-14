package com.conasg.modernwarfare.core;

/**
 * The physical limits that produce realism — all derived from airspeed. These are the
 * functions that make bad launches fail on their own: a slow missile simply cannot
 * generate the lateral force to steer or hold altitude, so it falls.
 *
 * <p>Model: available lateral acceleration is the lesser of an aerodynamic term that
 * grows with the square of airspeed ({@code aeroTurnCoeff·v²}) and a fixed structural
 * g-limit. Turn rate is that acceleration divided by speed — which peaks at a "corner
 * speed" and falls off both below it (no lift) and above it (g-limited), exactly like a
 * real airframe.
 */
public final class AeroLimits {

    private AeroLimits() {
    }

    /** Maximum lateral (turning) acceleration available at this speed, blocks/s². */
    public static double maxLateralAccel(double speed, MissileConfig c) {
        double aero = c.aeroTurnCoeff() * speed * speed;
        return Math.min(aero, c.maxStructuralLateralAccel());
    }

    /** Maximum rate the velocity vector can be rotated at this speed, radians/s. */
    public static double maxTurnRate(double speed, MissileConfig c) {
        if (speed < 1e-3) {
            return 0.0;
        }
        return maxLateralAccel(speed, c) / speed;
    }

    /** Drag deceleration at this speed, blocks/s² (always opposes motion). */
    public static double dragDecel(double speed, MissileConfig c) {
        return c.dragCoeff() * speed * speed;
    }

    /**
     * The minimum speed at which the airframe can just counteract gravity with lateral
     * lift (aero lateral accel == gravity). Below this it cannot hold level flight.
     * Useful as a sanity threshold and for tests.
     */
    public static double minControlSpeed(MissileConfig c) {
        return Math.sqrt(c.gravity() / c.aeroTurnCoeff());
    }
}
