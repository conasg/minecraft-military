package com.conasg.modernwarfare.core.flight;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * The cradle a drone was launched on, once its booster is burnt out and it has let go. It is light and catches the wind, so it
 * falls back at once, and it tumbles.
 *
 * @param from     where the drone was at that moment
 * @param velocity how fast it flew, blocks a second
 * @param below    unit vector out of the drone's belly, the way the cradle is pushed off
 */
public record CradleDrop(Vec3 from, Vec3 velocity, Vec3 below) {

    private static final double GRAVITY = 16;
    /** The share of its speed the wind takes each second, as the rate of an exponential. */
    private static final double DRAG = 1.8;
    private static final double PUSHED = 4;
    private static final double TUMBLES = 260;

    public Vec3 at(double seconds) {
        double carried = (1 - Math.exp(-DRAG * seconds)) / DRAG;
        return from.add(velocity.add(below.scale(PUSHED)).scale(carried)).add(0, -GRAVITY / DRAG * (seconds - carried), 0);
    }

    /** How far its front has dropped by then, in degrees. */
    public double tumble(double seconds) {
        return TUMBLES * seconds * seconds / (0.6 + seconds);
    }
}
