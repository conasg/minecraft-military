package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * Something that is after an aircraft, for the warning to its crew.
 *
 * @param velocity blocks per second
 */
public record Threat(Kind kind, Vec3 position, Vec3 velocity) {

    /** From the least urgent to the most. */
    public enum Kind {
        /** A radar that is not on the crew's side sees them. */
        RADAR,
        /** Somebody holds them in the sight of a missile that has not been fired. */
        LOCK,
        /** A missile is on its way to them. */
        MISSILE
    }

    /** Thrown this long before the missile arrives, or a little less, decoys work best. */
    private static final double DECOYS_IN_TIME = 1.8;
    private static final double SLOWEST = 5;
    private static final int LONG_WAIT = 10;
    private static final int SHORT_WAIT = 3;

    /** How long until it arrives, or infinity if it is not coming closer. */
    public double seconds(Vec3 aircraft, Vec3 moving) {
        Vec3 to = aircraft.sub(position);
        double away = to.length();
        if (away < 1) {
            return 0;
        }
        double closing = velocity.sub(moving).dot(to) / away;
        return closing < SLOWEST ? Double.POSITIVE_INFINITY : away / closing;
    }

    public static boolean isTimeForDecoys(double seconds) {
        return seconds < DECOYS_IN_TIME;
    }

    /** Ticks from one beep to the next. They come faster as it gets near. */
    public static int beepTicks(double seconds) {
        return (int) Math.round(Vec3.clamp(SHORT_WAIT + (seconds - 1) * 1.4, SHORT_WAIT, LONG_WAIT));
    }

    /** Where it is, seen by somebody who looks that way: 0 is ahead, 90 to the right, 180 behind. In degrees. */
    public double bearing(Vec3 aircraft, Vec3 look) {
        Vec3 to = position.sub(aircraft);
        double ahead = to.x() * look.x() + to.z() * look.z();
        double right = to.z() * look.x() - to.x() * look.z();
        return Math.toDegrees(Math.atan2(right, ahead));
    }
}
