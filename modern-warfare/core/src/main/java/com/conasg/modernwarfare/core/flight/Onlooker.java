package com.conasg.modernwarfare.core.flight;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.List;
import java.util.function.DoubleFunction;

/**
 * Somebody or something that a missile must really be there for: a player, a camera, a radar, a gun, or its own target.
 * Away from all of them it is only worked out, and no land is loaded for it.
 *
 * @param speed blocks a second, whichever way: it may turn towards the missile at any time
 * @param reach how far away it matters, in blocks. Height does not count
 */
public record Onlooker(Vec3 at, double speed, double reach) {

    /** How far ahead we look, in seconds. */
    public static final int LOOKS_AHEAD = 14;

    /**
     * Seconds until the missile may first matter to one of them, or infinity if that is more than {@link #LOOKS_AHEAD} away.
     *
     * @param way where the missile is after so many seconds
     */
    public static double soonest(DoubleFunction<Vec3> way, List<Onlooker> all) {
        for (int second = 0; second <= LOOKS_AHEAD; second++) {
            Vec3 there = way.apply(second);
            for (Onlooker one : all) {
                if (one.at.horizontalDistance(there) <= one.reach + one.speed * second) {
                    return second;
                }
            }
        }
        return Double.POSITIVE_INFINITY;
    }
}
