package com.conasg.modernwarfare.core.charge;

import com.conasg.modernwarfare.core.math.Vec3;

/** The steel balls that a Claymore throws out in front of it, in a flat fan. */
public final class BallFan {

    /** Half of its width, as a cosine: 30 degrees to each side. */
    private static final double HALF = Math.cos(Math.toRadians(30));
    /** Up and down it spreads by this much for each block forwards. */
    private static final double SPREADS_UP = 0.22;
    private static final double TALL = 1.2;
    private static final double KILLS = 10;
    public static final double REACH = 22;
    private static final double WORST = 40;
    private static final double LEAST = 4;

    private BallFan() {
    }

    /**
     * Damage to somebody there with nothing in between. 20 kills.
     *
     * @param facing of length 1, along the ground
     */
    public static double damage(Vec3 from, Vec3 facing, Vec3 target) {
        Vec3 to = target.sub(from);
        double far = to.horizontalLength();
        if (far > REACH || Math.abs(to.y()) > TALL + SPREADS_UP * far) {
            return 0;
        }
        if (far > 0.8 && to.horizontalUnit().dot(facing) < HALF) {
            return 0;
        }
        if (far <= 0.8 && to.dot(facing) < -0.2) {
            return 0;
        }
        return far <= KILLS ? WORST : WORST + (LEAST - WORST) * (far - KILLS) / (REACH - KILLS);
    }
}
