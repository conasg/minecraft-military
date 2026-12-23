package com.conasg.modernwarfare.core.flight;

import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.math.Vec3;

/**
 * A drone's start from an inclined rail: it sits still while its engine runs up, then a rocket booster
 * pushes it up the rail and on in the same straight line until the booster is spent.
 *
 * @param start     where it sits on the rail
 * @param direction unit vector up the rail
 */
public record RailLaunch(Vec3 start, Vec3 direction) {

    /** Seconds the engine runs before the booster lights. */
    public static final double RUN_UP = 1.1;
    public static final double BOOST = 0.9;
    private static final double ACCELERATION = 32.0;
    /** Its tail is off the end of the rail after this many blocks. */
    private static final double RAIL_LENGTH = 2.5;

    public RailLaunch {
        direction = direction.normalize();
    }

    /** Rebuilds a launch that was {@code time} seconds old at {@code position}. */
    public static RailLaunch resumed(Vec3 position, Vec3 direction, double time) {
        return new RailLaunch(position.sub(direction.normalize().scale(travelled(time))), direction);
    }

    /** Blocks covered {@code time} seconds after the order to launch. */
    public static double travelled(double time) {
        double t = Vec3.clamp(time - RUN_UP, 0.0, BOOST);
        return 0.5 * ACCELERATION * t * t;
    }

    public MissileState at(double time) {
        double speed = ACCELERATION * Vec3.clamp(time - RUN_UP, 0.0, BOOST);
        return new MissileState(start.add(direction.scale(travelled(time))), direction.scale(speed));
    }

    public boolean isLit(double time) {
        return time > RUN_UP;
    }

    public boolean isOffRail(double time) {
        return travelled(time) >= RAIL_LENGTH;
    }

    public boolean isSpent(double time) {
        return time >= RUN_UP + BOOST;
    }
}
