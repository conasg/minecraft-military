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
    private static final double LEAVES = 22;
    /** It flies straight until it is clear of the rotor and the hull. */
    private static final double CLEAR = 0.25;
    private static final double BURNS = 1.5;
    private static final double DRAG = 0.05;
    /** How hard it turns, in blocks per second each second. */
    private static final double TURNS = 300;
    /** It climbs this share of the way still to go, but no more than so many blocks, and nothing this close. */
    private static final double CLIMBS = 0.36;
    private static final double HIGHEST = 34;
    private static final double DIVES = 20;
    /** A fooled one passes its target by this much if it has the room. */
    private static final double SWERVES = 60;
    /** Pointing further from the target than this, as a cosine, it has flown past. */
    private static final double PAST = -0.2;

    private Vec3 position;
    private Vec3 velocity;
    private double age;
    private double flown;
    private boolean lost;

    /**
     * @param way     which way the rail points, one block long
     * @param carried how fast the aircraft goes, in blocks per second
     */
    public HunterFlight(Vec3 rail, Vec3 way, Vec3 carried) {
        position = rail;
        velocity = way.scale(LEAVES + Math.max(0, carried.dot(way)));
    }

    public Vec3 position() {
        return position;
    }

    public Vec3 velocity() {
        return velocity;
    }

    public boolean isBurning() {
        return age < BURNS;
    }

    public boolean isArmed() {
        return flown >= ARMS_AFTER;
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
        speed = isBurning() ? Math.min(FASTEST, speed + FASTEST / BURNS * TICK) : speed * (1 - DRAG * TICK);
        if (!lost && age > CLEAR) {
            Vec3 aim = target.add(moving.scale(position.distance(target) / Math.max(speed, FASTEST / 2)));
            if (climbs) {
                aim = aim.add(0, Vec3.clamp((position.horizontalDistance(aim) - DIVES) * CLIMBS, 0, HIGHEST), 0);
            }
            Vec3 toward = aim.sub(position).normalize();
            if (isArmed() && way.dot(toward) < PAST) {
                lost = true;
            } else {
                way = way.rotateTowards(toward, TURNS / speed * TICK);
            }
        }
        velocity = way.scale(speed);
        if (lost) {
            velocity = velocity.add(0, -ShellKind.GRAVITY * TICK, 0);
        }
        position = position.add(velocity.scale(TICK));
        flown += velocity.length() * TICK;
    }
}
