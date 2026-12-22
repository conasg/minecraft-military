package com.conasg.modernwarfare.core.drone;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * Slows the drone as it nears the ground. Coming straight down is taken as wanting to land; any forward or
 * sideways stick turns the help off, so an attack dive keeps its speed.
 */
public final class LandingAssist {

    private static final double TOUCHDOWN_RATE = 1.5;
    private static final double RATE_PER_BLOCK = 0.8;
    private static final double FASTEST_RATE = 10.0;
    private static final double STICK_DEADZONE = 0.05;
    /** Faster over the ground than this is still flying, not landing. */
    private static final double DRIFT_SPEED = 4.0;
    private static final double BRAKING_PER_SPEED = 2.0;

    private LandingAssist() {
    }

    /** Fastest safe descent this far above the ground (blocks/s). */
    public static double descentRate(double height) {
        return Vec3.clamp(TOUCHDOWN_RATE + RATE_PER_BLOCK * Math.max(0, height), TOUCHDOWN_RATE, FASTEST_RATE);
    }

    public static boolean isLandingApproach(DroneInputs in, Vec3 velocity) {
        return in.climb() < 0 && Math.abs(in.pitch()) < STICK_DEADZONE && Math.abs(in.roll()) < STICK_DEADZONE
                && Math.hypot(velocity.x(), velocity.z()) < DRIFT_SPEED;
    }

    /** The pilot's sticks, with the descent eased if they are coming straight down. */
    public static DroneInputs ease(DroneInputs in, Vec3 velocity, double height, DroneConfig cfg) {
        return isLandingApproach(in, velocity)
                ? new DroneInputs(in.pitch(), in.roll(),
                        Math.max(in.climb(), -descentRate(height) / cfg.maxDescentRate()), in.yawRate())
                : in;
    }

    /** Sticks that stop the drone where it is, then set it down. */
    public static DroneInputs autopilot(DroneState s, double height, DroneConfig cfg) {
        Vec3 v = s.velocity();
        double sin = Math.sin(s.yawRad());
        double cos = Math.cos(s.yawRad());
        double forward = v.x() * sin + v.z() * cos;
        double right = v.z() * sin - v.x() * cos;
        boolean drifting = Math.hypot(v.x(), v.z()) > DRIFT_SPEED;
        return new DroneInputs(-forward * BRAKING_PER_SPEED / cfg.tiltAccel(), -right * BRAKING_PER_SPEED / cfg.tiltAccel(),
                drifting ? 0 : -descentRate(height) / cfg.maxDescentRate(), 0);
    }
}
