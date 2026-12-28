package com.conasg.modernwarfare.core.mortar;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sensing.LineOfSight;

/** Whether somebody, or a camera, sees a round come down. They have to look that way, and nothing may be in between. */
public final class Spotter {

    /** Beyond this nobody can tell where it fell. */
    public static final double REACH = 400;
    /** How far from the middle of their view it may be, as a cosine. */
    private static final double VIEW = Math.cos(Math.toRadians(50));
    /** The burst itself, or the earth and smoke it throws up. */
    private static final double BURST = 1.0;
    private static final double SMOKE = 5.0;

    private Spotter() {
    }

    /**
     * @param look  a unit vector
     * @param sight what is in the way
     */
    public static boolean sees(Vec3 eye, Vec3 look, Vec3 hit, LineOfSight sight) {
        Vec3 way = hit.add(0, BURST, 0).sub(eye);
        double far = way.length();
        if (far > REACH || (far > 2 && way.dot(look) < VIEW * far)) {
            return false;
        }
        return sight.isClear(eye, hit.add(0, BURST, 0)) || sight.isClear(eye, hit.add(0, SMOKE, 0));
    }
}
