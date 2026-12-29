package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * Keeps a plane on the way it was going, at the height it had, while nobody is at the controls.
 *
 * @param way    level, and one block long
 * @param height where its wheels would be, in blocks
 */
public record Autopilot(Vec3 way, double height) {

    /** It climbs or sinks one block for every so many ahead, for each block it is off its height. */
    private static final double CORRECTS = 0.02;
    private static final double STEEPEST = 0.12;
    /** The throttle it goes to, and how close is good enough. */
    private static final double THROTTLE = 0.62;
    private static final double CLOSE = 0.04;

    public DriverInput fly(VehicleState now) {
        double climb = Math.clamp((height - now.position().y()) * CORRECTS, -STEEPEST, STEEPEST);
        double off = THROTTLE - now.throttle();
        return DriverInput.flying(Math.abs(off) < CLOSE ? 0 : Math.signum(off), 0, false, new Vec3(way.x(), climb, way.z()).normalize());
    }
}
