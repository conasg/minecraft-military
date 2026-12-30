package com.conasg.modernwarfare.core.flight;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * What somebody watching a missile is shown while news of it comes late or in a rush. Their game has flown it on by itself
 * meanwhile, so the next place it hears of may lie a little to the side or behind.
 */
public final class SeenFlight {

    private static final double STILL = 0.05;
    /** The cosine of how far the way it was moved may be off the way it flies. */
    private static final double BELIEVABLE = Math.cos(Math.toRadians(20));
    /** Moved further back than this, it really is somewhere else. */
    private static final double SOMEWHERE_ELSE = 8;

    private SeenFlight() {
    }

    /**
     * Which way its nose points.
     *
     * @param moved    how it was moved on the screen in this tick
     * @param velocity how it flies, blocks a tick
     */
    public static Vec3 course(Vec3 moved, Vec3 velocity) {
        double speed = velocity.length();
        double far = moved.length();
        if (speed < STILL) {
            return moved;
        }
        return far > speed * 0.3 && moved.dot(velocity) > BELIEVABLE * far * speed ? moved : velocity;
    }

    /** Whether it would be seen jumping back, and should rather wait where it is. */
    public static boolean slipsBack(Vec3 moved, Vec3 velocity) {
        return velocity.length() > STILL && moved.dot(velocity) < 0 && moved.length() < SOMEWHERE_ELSE;
    }
}
