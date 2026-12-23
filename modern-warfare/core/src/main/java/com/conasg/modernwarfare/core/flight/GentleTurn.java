package com.conasg.modernwarfare.core.flight;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * Eases an aircraft from the course it was launched on to the one its guidance wants. Heading and climb
 * change separately, so a target behind it means a wide turn and never a loop.
 */
final class GentleTurn {

    private static final double HEADING_RATE = 0.9;
    private static final double CLIMB_RATE = 0.45;
    /** Seconds to build up to those rates. */
    private static final double RAMP = 0.6;
    private static final double SETTLED = Math.toRadians(1.0);

    private double heading;
    private double climb;
    private double time;
    private boolean done;

    GentleTurn(Vec3 course) {
        heading = Math.atan2(course.x(), course.z());
        climb = Math.asin(Vec3.clamp(course.normalize().y(), -1.0, 1.0));
    }

    /** The course to hold now, on the way to {@code wanted}. */
    Vec3 step(Vec3 wanted, double dt) {
        time += dt;
        double share = Math.min(1.0, time / RAMP) * dt;
        Vec3 unit = wanted.normalize();
        double climbLeft = Math.asin(Vec3.clamp(unit.y(), -1.0, 1.0)) - climb;
        double headingLeft = Math.IEEEremainder(Math.atan2(unit.x(), unit.z()) - heading, Math.PI * 2.0);
        climb += Vec3.clamp(climbLeft, -CLIMB_RATE * share, CLIMB_RATE * share);
        heading += Vec3.clamp(headingLeft, -HEADING_RATE * share, HEADING_RATE * share);
        done = Math.abs(climbLeft) < SETTLED && Math.abs(headingLeft) < SETTLED;
        double level = Math.cos(climb);
        return new Vec3(Math.sin(heading) * level, Math.sin(climb), Math.cos(heading) * level);
    }

    boolean isDone() {
        return done;
    }
}
