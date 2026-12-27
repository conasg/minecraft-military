package com.conasg.modernwarfare.core.strike;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * A small bomb with wings. It has no motor: height is all it has to spend, and it glides to wherever the drone's camera
 * points until it gets there. The camera may move on to something else meanwhile, and the bomb follows as far as it can.
 */
public final class GuidedBomb {

    public static final double GRAVITY = 18;
    /** It cannot go off before it has come this far. */
    public static final double ARMS_AFTER = 20;
    public static final int LONGEST = 600;

    private static final double TICK = 0.05;
    private static final double DRAG = 0.0046;
    /** How hard its wings can pull at this speed, and the most they stand. */
    private static final double PULLS = 0.026;
    private static final double MOST = 38;
    /** How soon it has turned to where it wants to go, seconds. */
    private static final double TURNS = 0.35;
    /** Turning costs speed. */
    private static final double COSTS = 0.09;
    /** It comes at the target from this far above the straight line, as a share of the way to go, so that it can still reach it. */
    private static final double KEEPS_HEIGHT = 0.30;
    private static final double DIVES = 25;
    private static final double PAST = -0.2;

    private Vec3 position;
    private Vec3 velocity;
    private double flown;
    private boolean lost;

    /** @param velocity how fast the drone goes that lets it go */
    public GuidedBomb(Vec3 position, Vec3 velocity) {
        this.position = position;
        this.velocity = velocity.add(0, -2, 0);
    }

    public Vec3 position() {
        return position;
    }

    public Vec3 velocity() {
        return velocity;
    }

    public boolean isArmed() {
        return flown >= ARMS_AFTER;
    }

    /**
     * One tick.
     *
     * @param target where it should go, or null if nobody shows it any more. Then it just falls
     * @param moving how fast that goes, blocks per second
     */
    public void step(Vec3 target, Vec3 moving) {
        double speed = Math.max(1, velocity.length());
        Vec3 way = velocity.scale(1 / speed);
        Vec3 lift = Vec3.ZERO;
        if (target != null && !lost) {
            Vec3 aim = target.add(moving.scale(position.distance(target) / speed));
            double far = position.horizontalDistance(aim);
            double spare = position.y() - aim.y();
            aim = aim.add(0, Vec3.clamp((far - DIVES) * KEEPS_HEIGHT, 0, Math.max(0, spare * 0.7)), 0);
            Vec3 toward = aim.sub(position).normalize();
            if (isArmed() && way.dot(toward) < PAST) {
                lost = true;
            } else {
                double off = Math.acos(Vec3.clamp(way.dot(toward), -1, 1));
                Vec3 across = toward.sub(way.scale(way.dot(toward)));
                lift = across.length() < 1e-6 ? Vec3.ZERO : across.normalize().scale(off * speed / TURNS);
                Vec3 up = Vec3.UP.sub(way.scale(way.y()));
                lift = lift.add(up.scale(GRAVITY)); // and what it takes not to sag
                double most = Math.min(MOST, PULLS * speed * speed);
                lift = lift.length() > most ? lift.scale(most / lift.length()) : lift;
            }
        }
        Vec3 pulls = lift.add(0, -GRAVITY, 0).sub(way.scale(DRAG * speed * speed + COSTS * lift.length()));
        velocity = velocity.add(pulls.scale(TICK));
        position = position.add(velocity.scale(TICK));
        flown += velocity.length() * TICK;
    }

    /** Whether a bomb let go here and now would get to a place that keeps still. */
    public static boolean reaches(Vec3 from, Vec3 velocity, Vec3 target) {
        GuidedBomb bomb = new GuidedBomb(from, velocity);
        for (int i = 0; i < LONGEST; i++) {
            bomb.step(target, Vec3.ZERO);
            if (bomb.position.distance(target) < bomb.velocity.length() * TICK + 1.5) {
                return bomb.isArmed();
            }
            if (bomb.lost || bomb.position.y() < target.y() - 3) {
                return false;
            }
        }
        return false;
    }
}
