package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * Somebody on their feet in a vehicle that moves. They feel a pull toward the floor that is not quite the one of the earth:
 * it leans whenever the vehicle speeds up, brakes, turns or tilts. A little of that only makes them sway. More of it and their
 * shoes lose their grip, and they slide until a wall stops them. If the floor drops away faster than they fall, they float.
 *
 * <p>Everything here is in the vehicle's space, in blocks and seconds.
 */
public final class Footwork {

    private static final double TICK = 0.05;
    private static final double GRAVITY = 9.81;
    /** How far the pull may lean before somebody slides, as a share of what presses them to the floor. */
    private static final double GRIP = 0.50;
    /** What slows them once they do. */
    private static final double SLIDING = 0.45;
    private static final double FASTEST = 8.0;
    /** Shorter jolts than this many ticks hardly count: knees take them. */
    private static final double KNEES = 5.0;
    private static final double HARDEST = 3 * GRAVITY;
    /** Farther than this in a tick and it was put somewhere else, not flown there. */
    private static final double JUMPED = 8.0;

    private static final double LEANS = 0.45;
    private static final double MOST_SWAY = 0.2;
    private static final double SPRING = 45;
    private static final double DAMPING = 4.5;
    private static final double KNOCK = 0.35;

    private Vec3 velocity;
    private Vec3 felt = new Vec3(0, -GRAVITY, 0);
    private Vec3 slip = Vec3.ZERO;
    private double rise;
    private boolean onFloor = true;
    private Vec3 sway = Vec3.ZERO;
    private Vec3 swaying = Vec3.ZERO;

    /**
     * One tick.
     *
     * @param before how the vehicle was
     * @param now    and how it is
     * @param feet   where they stand, with their own steps already in it
     * @param slope  how steeply the floor falls toward the back, in radians
     * @param jumps  whether their own legs are taking them off it
     * @return where they get to if nothing is in the way. Tell {@link #meet} what was
     */
    public Vec3 move(VehicleState before, VehicleState now, Vec3 feet, double slope, boolean jumps) {
        feel(before, now, feet);
        Vec3 up = new Vec3(0, Math.cos(slope), -Math.sin(slope));
        double weight = -felt.dot(up);
        Vec3 along = felt.add(up.scale(weight));
        if (!onFloor || jumps) {
            rise += (felt.y() + GRAVITY) * TICK; // the game has them fall as fast as in a room that stands still
            slip = slip.add(new Vec3(felt.x(), 0, felt.z()).scale(TICK));
        } else if (weight < 0) {
            rise -= weight * TICK;
            slip = slip.add(along.scale(TICK));
        } else {
            rise = 0;
            boolean slides = slip.lengthSq() > 1e-6 || along.length() > GRIP * weight;
            if (slides) {
                slip = slip.add(along.scale(TICK));
                double speed = slip.length();
                double slower = Math.max(0, speed - SLIDING * weight * TICK);
                slip = speed < 1e-9 ? Vec3.ZERO : slip.scale(slower / speed);
            }
        }
        slip = new Vec3(slip.x(), 0, slip.z());
        if (slip.length() > FASTEST) {
            slip = slip.normalize().scale(FASTEST);
        }
        sway();
        return feet.add(slip.x() * TICK, rise * TICK, slip.z() * TICK);
    }

    /** Its movement is not to be believed just now, as somebody else has begun to work it out. Only the slope of the floor counts. */
    public void ignoreJolt() {
        velocity = null;
    }

    private void feel(VehicleState before, VehicleState now, Vec3 feet) {
        Vec3 way = now.toWorld(feet).sub(before.toWorld(feet));
        if (way.length() > JUMPED) {
            velocity = null;
            return;
        }
        Vec3 speed = way.scale(1 / TICK);
        Vec3 last = velocity;
        velocity = speed;
        Vec3 change = last == null ? Vec3.ZERO : speed.sub(last).scale(1 / TICK);
        if (change.length() > HARDEST) {
            change = change.normalize().scale(HARDEST);
        }
        Vec3 pull = now.rotation().inverse().rotate(new Vec3(0, -GRAVITY, 0).sub(change));
        felt = felt.add(pull.sub(felt).scale(1 / KNEES));
    }

    private void sway() {
        // They try to stand along the pull, and always do a little too much
        Vec3 wanted = new Vec3(-felt.x(), 0, -felt.z()).scale(LEANS / Math.max(GRAVITY / 2, felt.length()));
        swaying = swaying.add(wanted.sub(sway).scale(SPRING * TICK)).scale(Math.max(0, 1 - DAMPING * TICK));
        sway = sway.add(swaying.scale(TICK));
        if (sway.length() > MOST_SWAY) {
            sway = sway.normalize().scale(MOST_SWAY);
        }
    }

    /**
     * What stopped them.
     *
     * @param wanted what {@link #move} said
     * @param got    where they are after all
     * @param floor  whether that is on the floor. The game itself does not know, as there are no blocks under them
     * @return how hard they hit a wall or the ceiling, in blocks per second
     */
    public double meet(Vec3 wanted, Vec3 got, boolean floor) {
        onFloor = floor;
        double x = Math.abs(wanted.x() - got.x()) > 1e-6 ? slip.x() : 0;
        double z = Math.abs(wanted.z() - got.z()) > 1e-6 ? slip.z() : 0;
        double y = got.y() < wanted.y() - 1e-6 ? Math.max(0, rise) : 0;
        if (Math.abs(got.y() - wanted.y()) > 1e-6) {
            rise = 0;
        }
        slip = slip.sub(new Vec3(x, 0, z));
        swaying = swaying.add(new Vec3(x, 0, z).scale(KNOCK));
        return Math.sqrt(x * x + y * y + z * z);
    }

    /** How far the top of somebody leans out over their feet, as a share of their height. */
    public Vec3 leaning() {
        return sway;
    }

    /** How fast they slide over the floor. */
    public Vec3 slipping() {
        return slip;
    }
}
