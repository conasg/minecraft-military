package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.function.DoubleBinaryOperator;

/** What the ground in front of an aircraft means for it, if it flies on as it does now. From the least urgent to the most. */
public enum GroundAhead {
    CLEAR,
    /** It is near the ground and still sinking. */
    LOW,
    /** Something rises in its way, such as a hill. There is time to go round or over it. */
    TERRAIN,
    /** It is about to hit. */
    PULL_UP;

    private static final double STEP = 0.2;
    private static final double ROOM = 3;

    private static final double PLANE_PULLS = 3.0;
    /** Out of level flight it gets over a hill more easily than out of a dive. */
    private static final double PLANE_CLIMBS = 2.2;
    private static final double PLANE_SEES = 6.5;
    /** Land at least this much higher than below the plane is a hill, not the ground it dives at. */
    private static final double HILL = 12;
    private static final double PLANE_LOW = 45;
    private static final double PLANE_SINKS = 4;

    private static final double HELICOPTER_PULLS = 1.8;
    /** Slower than this it is only landing. A helicopter told to sink does so at 9 blocks a second. */
    private static final double HARD_LANDING = 10.5;
    private static final double HARD_BUMP = 12;
    private static final double HELICOPTER_LOW = 16;
    private static final double HELICOPTER_SINKS = 5;

    /**
     * @param land    height of the ground at x and z, or NaN if nobody knows
     * @param landing whether it comes down slowly on its wheels, as it should
     */
    public static GroundAhead plane(VehicleState now, DoubleBinaryOperator land, boolean landing) {
        if (landing) {
            return CLEAR;
        }
        Vec3 at = now.position();
        double below = land.applyAsDouble(at.x(), at.z());
        double hits = hits(now, land, PLANE_SEES);
        if (hits <= PLANE_SEES) {
            Vec3 there = at.add(now.velocity().scale(hits));
            boolean hill = land.applyAsDouble(there.x(), there.z()) > below + HILL;
            if (hits <= (hill ? PLANE_CLIMBS : PLANE_PULLS)) {
                return PULL_UP;
            }
            if (hill) {
                return TERRAIN;
            }
        }
        return at.y() - below < PLANE_LOW && now.velocity().y() < -PLANE_SINKS ? LOW : CLEAR;
    }

    public static GroundAhead helicopter(VehicleState now, DoubleBinaryOperator land) {
        Vec3 v = now.velocity();
        boolean hard = -v.y() > HARD_LANDING || v.horizontalLength() > HARD_BUMP;
        if (hard && hits(now, land, HELICOPTER_PULLS) <= HELICOPTER_PULLS) {
            return PULL_UP;
        }
        double height = now.position().y() - land.applyAsDouble(now.position().x(), now.position().z());
        return height < HELICOPTER_LOW && v.y() < -HELICOPTER_SINKS ? LOW : CLEAR;
    }

    /** Seconds until it meets the ground, give or take some room, or infinity if it does not within that time. */
    private static double hits(VehicleState now, DoubleBinaryOperator land, double within) {
        double room = now.velocity().horizontalLength() > HARD_BUMP ? ROOM : 0;
        int steps = (int) Math.ceil(within / STEP);
        for (int i = 1; i <= steps; i++) {
            Vec3 at = now.position().add(now.velocity().scale(i * STEP));
            if (at.y() < land.applyAsDouble(at.x(), at.z()) + room) {
                return i * STEP;
            }
        }
        return Double.POSITIVE_INFINITY;
    }
}
