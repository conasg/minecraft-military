package com.conasg.modernwarfare.core;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * Instantaneous kinematic state of a missile: where it is and how it's moving.
 *
 * <p>Orientation is not stored — in the scripted-kinematics model the body simply
 * points along its velocity, so the integration layer derives render yaw/pitch from
 * {@link #velocity()}. Anything stateful beyond position/velocity (phase, timers,
 * status) lives on the {@code FlightController}, not here.
 */
public record MissileState(Vec3 position, Vec3 velocity) {

    private static final double EPS = 1e-6;

    public double speed() {
        return velocity.length();
    }

    public double horizontalSpeed() {
        return velocity.horizontalLength();
    }

    /** Unit velocity direction, or {@code null}-safe fallback handled by callers. */
    public Vec3 forward() {
        return velocity.normalize();
    }

    /**
     * Flight-path angle: the angle of the velocity vector above horizontal, in radians.
     * Positive = climbing, negative = descending. Zero when stationary.
     */
    public double flightPathAngle() {
        double s = speed();
        if (s < EPS) {
            return 0.0;
        }
        return Math.asin(Vec3.clamp(velocity.y() / s, -1.0, 1.0));
    }
}
