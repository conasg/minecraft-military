package com.conasg.modernwarfare.core.flight;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * Turns a missile's body smoothly from upright in its tube onto its course. Its path is no guide at first,
 * since a missile that is hardly moving can change direction in an instant and its body cannot.
 */
final class LaunchAttitude {

    /** Once it flies this fast (blocks/s) the fins hold it nose first. */
    private static final double FIN_SPEED = 32.0;
    private static final double HANGING_SPEED = 12.0;
    private static final double EAGERNESS = 5.0;
    private static final double MAX_RATE = 1.9;
    private static final double RATE_PER_SPEED = 0.06;
    private static final double RATE_GAIN = 7.0;
    private static final double SETTLED_ANGLE = Math.toRadians(1.5);

    private Vec3 nose;
    private double rate;
    private boolean settled;

    /** Upright, but leaning a hair towards {@code bearing} so that it never has to roll to face it. */
    LaunchAttitude(Vec3 bearing) {
        nose = Vec3.UP.add(bearing.scale(0.01)).normalize();
    }

    void step(Vec3 velocity, Vec3 commanded, double dt) {
        if (settled) {
            return;
        }
        double speed = velocity.length();
        double fins = Vec3.clamp((speed - HANGING_SPEED) / (FIN_SPEED - HANGING_SPEED), 0.0, 1.0);
        Vec3 course = velocity.normalize();
        Vec3 wanted = commanded.normalize().lerp(course, fins).normalize();
        if (wanted.equals(Vec3.ZERO)) {
            return;
        }
        double off = Math.acos(Vec3.clamp(nose.dot(wanted), -1.0, 1.0));
        rate = Math.min(Math.min(rate + RATE_GAIN * dt, MAX_RATE + RATE_PER_SPEED * speed), off * EAGERNESS);
        nose = nose.rotateTowards(wanted, rate * dt);
        settled = fins >= 1.0 && off < SETTLED_ANGLE;
    }

    /** Where the nose points, or null once it simply follows the direction of flight. */
    Vec3 nose() {
        return settled ? null : nose;
    }
}
