package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * A missile that finds its own way to what it was shown, so whoever fired it can turn away. Against something on the
 * ground it climbs first and comes down from above, over walls and onto thin roofs.
 *
 * <p>Real ones go well past the speed of sound. This is slowed as much as the other missiles are.
 */
public final class HunterFlight {

    public static final double FASTEST = 130;
    /** It cannot go off before it has come this far. */
    public static final double ARMS_AFTER = 25;

    private static final double TICK = 0.05;
    private static final double DRAG = 0.05;
    /** A fooled one passes its target by this much if it has the room. */
    private static final double SWERVES = 60;
    /** Pointing further from the target than this, as a cosine, it has flown past. */
    private static final double PAST = -0.2;

    /**
     * How one of them flies.
     *
     * @param fastest  blocks per second
     * @param leaves   how fast it is thrown out, before its motor does anything
     * @param waits    seconds until its motor lights
     * @param clear    seconds in which it flies straight, until it is clear of whatever fired it
     * @param burns    seconds
     * @param turns    how hard it turns, in blocks per second each second
     * @param climbs   coming from above, it climbs this many times the way still to go
     * @param highest  but no more than so many blocks
     * @param dives    and nothing this close
     * @param armsAfter it cannot go off before it has come this far
     */
    public record Profile(double fastest, double leaves, double waits, double clear, double burns, double turns, double climbs,
                          double highest, double dives, double armsAfter) {
        /** From a rail under an aircraft. */
        public static final Profile AIRCRAFT = new Profile(FASTEST, 22, 0, 0.25, 1.5, 300, 0.36, 34, 20, ARMS_AFTER);
        /**
         * From a tube on somebody's shoulder. A small charge throws it out and the motor lights only when it is some way off.
         * It comes down steeply enough to strike the roof of a tank.
         */
        public static final Profile SHOULDER = new Profile(90, 13, 0.35, 0.4, 1.6, 320, 1.4, 45, 4, 20);
    }

    private final Profile profile;
    private Vec3 position;
    private Vec3 velocity;
    private double age;
    private double flown;
    private boolean diving;
    private boolean lost;

    /**
     * @param way     which way the rail points, one block long
     * @param carried how fast the aircraft goes, in blocks per second
     */
    public HunterFlight(Vec3 rail, Vec3 way, Vec3 carried) {
        this(Profile.AIRCRAFT, rail, way, carried);
    }

    public HunterFlight(Profile profile, Vec3 rail, Vec3 way, Vec3 carried) {
        this.profile = profile;
        position = rail;
        velocity = way.scale(profile.leaves + Math.max(0, carried.dot(way)));
    }

    public Vec3 position() {
        return position;
    }

    public Vec3 velocity() {
        return velocity;
    }

    public boolean isBurning() {
        return age >= profile.waits && age < profile.waits + profile.burns;
    }

    public boolean isArmed() {
        return flown >= profile.armsAfter;
    }

    /** Whether it has given up. It falls from there. */
    public boolean isLost() {
        return lost;
    }

    public void lose() {
        lost = true;
    }

    /**
     * Where it goes after a decoy has fooled it: past the aircraft, on the side where the decoy is. Turning back for the
     * decoy itself would be more than it can do, and it would fly straight on.
     */
    public Vec3 swerve(Vec3 aircraft, Vec3 decoy) {
        Vec3 way = velocity.normalize();
        Vec3 aside = decoy.sub(aircraft);
        aside = aside.sub(way.scale(aside.dot(way)));
        aside = aside.length() > 0.5 ? aside.normalize() : way.anyPerpendicular();
        return aircraft.add(aside.scale(SWERVES)).add(way.scale(SWERVES));
    }

    /**
     * One tick.
     *
     * @param target where it is now
     * @param moving how fast it goes, in blocks per second
     * @param climbs whether to come at it from above
     */
    public void step(Vec3 target, Vec3 moving, boolean climbs) {
        age += TICK;
        double speed = velocity.length();
        Vec3 way = velocity.scale(1 / speed);
        speed = isBurning() ? Math.min(profile.fastest, speed + profile.fastest / profile.burns * TICK) : speed * (1 - DRAG * TICK);
        if (!lost && age > profile.clear) {
            Vec3 aim = target.add(moving.scale(position.distance(target) / Math.max(speed, profile.fastest / 2)));
            if (climbs) {
                double horizontal = position.horizontalDistance(aim);
                if (profile == Profile.SHOULDER) {
                    double turnRoom = speed * speed / profile.turns * (0.4 + 1.1 * Math.max(0, way.y()));
                    double ahead = Math.max(0, horizontal - turnRoom);
                    if (!diving && (ahead <= profile.dives || position.y() - aim.y() >= ahead * profile.climbs)) {
                        diving = true;
                    }
                    if (!diving) {
                        aim = aim.add(0, profile.highest, 0);
                    }
                } else {
                    aim = aim.add(0, Vec3.clamp((horizontal - profile.dives) * profile.climbs, 0, profile.highest), 0);
                }
            }
            Vec3 toward = aim.sub(position).normalize();
            boolean pitchingOver = climbs && diving && position.y() > target.y() + 4
                    && way.x() * toward.x() + way.z() * toward.z() > 0;
            if (isArmed() && !pitchingOver && way.dot(toward) < PAST) {
                lost = true;
            } else {
                way = way.rotateTowards(toward, profile.turns / speed * TICK);
            }
        }
        velocity = way.scale(speed);
        if (lost || age < profile.waits) {
            velocity = velocity.add(0, -ShellKind.GRAVITY * TICK, 0);
        }
        position = position.add(velocity.scale(TICK));
        flown += velocity.length() * TICK;
    }
}
