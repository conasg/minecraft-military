package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.List;
import java.util.Optional;

/**
 * Shooting at aircraft by hand with a pair of guns. The gunner follows the target, and is shown how far ahead of it to aim.
 */
public final class FlakAim {

    /** Further away than this, somebody turning would be long gone before the shells arrive. */
    public static final double REACH = 450;
    /** Where the shells of both guns cross if nothing says how far away the target is. */
    public static final double CROSS = 250;
    /** Nearer than this they would cross in front of the muzzles. */
    private static final double NEAREST = 15;
    /** How far from the middle of the sight something still counts as what the gunner is after, as a cosine. */
    private static final double ASIDE = Math.cos(Math.toRadians(15));

    /** How far a burst strays from where the guns point, and how much room a friend needs, in blocks. */
    private static final double ROOM = 8;
    private static final double STRAY = Math.toRadians(1.5);

    private FlakAim() {
    }

    /** Something the radar sees. The speed is in blocks per second. */
    public record Target(long id, Vec3 at, Vec3 moving) {
    }

    /** The one nearest to the middle of the sight, or whose lead is, if there is any within reach. */
    public static Optional<Target> wanted(ShellKind kind, Vec3 muzzle, Vec3 look, List<Target> seen) {
        Target best = null;
        double most = ASIDE;
        for (Target one : seen) {
            Vec3 to = one.at().sub(muzzle);
            double away = to.length();
            if (away < 1 || away > REACH) {
                continue;
            }
            double near = Math.max(to.dot(look) / away, lead(kind, muzzle, one).way().dot(look));
            if (near > most) {
                most = near;
                best = one;
            }
        }
        return Optional.ofNullable(best);
    }

    /**
     * Whether a burst fired now could hit one of these, which are on the gunner's own side.
     *
     * @param way which way the guns point, one block long
     */
    public static boolean endangers(ShellKind kind, Vec3 muzzle, Vec3 way, List<Target> friends) {
        for (Target one : friends) {
            Vec3 to = one.at().sub(muzzle);
            double away = to.length();
            if (away < 1 || away > REACH) {
                continue;
            }
            double enough = Math.cos(Math.max(STRAY, Math.atan(ROOM / away)));
            if (to.dot(way) / away > enough || lead(kind, muzzle, one).way().dot(way) > enough) {
                return true;
            }
        }
        return false;
    }

    public static GunLead.Aim lead(ShellKind kind, Vec3 muzzle, Target target) {
        return GunLead.at(kind, muzzle, Vec3.ZERO, target.at(), target.moving());
    }

    /**
     * Which way one of the two points, so that their shells cross.
     *
     * @param way   which way the pair points, one block long
     * @param aside from the middle between them to the end of this barrel
     * @param away  how far off they should cross
     */
    public static Vec3 toward(Vec3 way, Vec3 aside, double away) {
        return way.scale(Math.max(away, NEAREST)).sub(aside).normalize();
    }
}
