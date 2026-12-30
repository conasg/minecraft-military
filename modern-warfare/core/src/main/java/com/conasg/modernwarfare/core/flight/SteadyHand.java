package com.conasg.modernwarfare.core.flight;

import com.conasg.modernwarfare.core.math.Vec3;

/** Turns something with wings the way a pilot would: every turn builds up and eases off again, and none is too tight. */
final class SteadyHand {

    /** How much of what is left to turn it wants to have turned in a second. */
    private static final double EAGER = 3.5;
    /** Seconds to reach the fastest turn. */
    private static final double BUILDS_UP = 0.35;

    private final double fastest;
    private double heading = Double.NaN;
    private double rate;

    /** @param fastest how quickly it may turn, radians a second */
    SteadyHand(double fastest) {
        this.fastest = fastest;
    }

    private static double heading(Vec3 way) {
        return Math.atan2(way.x(), way.z());
    }

    /** Watches how it turns while something else steers, to take over in the middle of a turn. */
    void watch(Vec3 course, double dt) {
        double now = heading(course);
        rate = Double.isNaN(heading) ? 0 : Vec3.clamp(Math.IEEEremainder(now - heading, 2 * Math.PI) / dt, -fastest, fastest);
        heading = now;
    }

    /** Which way to go now. It climbs and sinks as {@code wanted}. */
    Vec3 step(Vec3 course, Vec3 wanted, double dt) {
        double now = heading(course);
        double left = Math.IEEEremainder(heading(wanted) - now, 2 * Math.PI);
        double change = fastest / BUILDS_UP * dt;
        rate += Vec3.clamp(Vec3.clamp(left * EAGER, -fastest, fastest) - rate, -change, change);
        heading = now + rate * dt;
        Vec3 unit = wanted.normalize();
        double level = Math.hypot(unit.x(), unit.z());
        return new Vec3(Math.sin(heading) * level, unit.y(), Math.cos(heading) * level);
    }
}
