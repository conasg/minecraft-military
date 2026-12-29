package com.conasg.modernwarfare.core.jammer;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * What comes out of the front of a handheld jammer: noise in a cone. It is far wider than a gun's aim, so a drone only has to be
 * kept near the middle, but unlike the jammer block it leaves everything else alone.
 */
public final class JammerBeam {

    /** From here on nothing gets through, in blocks. */
    public static final double REACH = 250;
    /** Up to here it is as strong as it gets. */
    public static final double STRONG = 100;
    /** What is left of it just inside its reach. */
    public static final double FAINT = 0.25;
    /** Half the width of the cone, in degrees: within the first it is at its strongest, beyond the second there is nothing. */
    public static final double MIDDLE = 5;
    public static final double EDGE = 12;

    private JammerBeam() {
    }

    /**
     * How strongly it is felt somewhere, from 0 to 1.
     *
     * @param look which way it points, of length 1
     */
    public static double strength(Vec3 from, Vec3 look, Vec3 at) {
        Vec3 to = at.sub(from);
        double away = to.length();
        if (away >= REACH) {
            return 0;
        }
        double off = away < 1e-6 ? 0 : Math.toDegrees(Math.acos(Math.clamp(to.dot(look) / away, -1.0, 1.0)));
        double across = Math.clamp((EDGE - off) / (EDGE - MIDDLE), 0.0, 1.0);
        double along = 1 - (1 - FAINT) * Math.clamp((away - STRONG) / (REACH - STRONG), 0.0, 1.0);
        return across * along;
    }
}
