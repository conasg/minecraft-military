package com.conasg.modernwarfare.core.drone;

/**
 * The motor spin-up fraction for a quadcopter: 0 = rotors stopped, 1 = rotors at speed. A standing
 * start winds it up over the spin-up time; cutting power winds it back down over the spin-down
 * time. The integration layer reads it two ways — the client renders it as the rotor-buzz spin-up,
 * and the entity gates takeoff on {@link #ready(double)} (the drone holds on the pad until the
 * rotors are up). Pure, stateless: one step maps (spool, running, dt) → spool.
 */
public final class MotorSpool {

    /** Spin-up fraction at/above which the rotors count as "at speed" — the takeoff gate opens. */
    public static final double READY = 0.97;

    private MotorSpool() {
    }

    /**
     * Advance the spin-up fraction one step toward 1 (running) or 0 (stopped), at a rate set by the
     * spin-up / spin-down times. Result clamped to [0, 1]; a zero (or negative) duration is instant.
     */
    public static double advance(double spool, boolean running, double dt,
                                 double upSeconds, double downSeconds) {
        double target = running ? 1.0 : 0.0;
        double seconds = running ? upSeconds : downSeconds;
        double step = seconds <= 0 ? 1.0 : dt / seconds;
        if (spool < target) {
            return Math.min(target, spool + step);
        }
        return Math.max(target, spool - step);
    }

    /** Rotors at speed: safe to take off, and the buzz is steady. */
    public static boolean ready(double spool) {
        return spool >= READY;
    }
}
