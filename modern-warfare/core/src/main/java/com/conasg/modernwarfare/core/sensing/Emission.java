package com.conasg.modernwarfare.core.sensing;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * What a radar that is switched on gives away. Its own echo has to come all the way back, so whoever only listens hears it
 * from much further off than it sees.
 *
 * @param range     how far the radar sees
 * @param facing    which way it looks, one block long
 * @param halfWidth how far to each side of that it looks, in radians. π or more if it turns all the way round
 */
public record Emission(Vec3 position, double range, Vec3 facing, double halfWidth) {

    /** How much further than it sees it is heard, by somebody it shines on, and by anybody else. */
    private static final double IN_BEAM = 2.0;
    private static final double ASIDE = 0.6;

    /** A radar that looks all round. */
    public static Emission allRound(Vec3 position, double range) {
        return new Emission(position, range, new Vec3(0, 0, 1), Math.PI);
    }

    /** Whether somebody there could hear it, if nothing is in the way. */
    public boolean reaches(Vec3 ear) {
        Vec3 to = ear.sub(position);
        double away = to.length();
        return away <= range * (away < 1 || shinesOn(to, away) ? IN_BEAM : ASIDE);
    }

    private boolean shinesOn(Vec3 to, double away) {
        return halfWidth >= Math.PI || to.dot(facing) / away >= Math.cos(halfWidth);
    }
}
