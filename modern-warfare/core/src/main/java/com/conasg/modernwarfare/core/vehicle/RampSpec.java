package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * A door at the back that folds down, and the room behind it that people can walk about in.
 *
 * @param hinge   its bottom edge
 * @param leans   how far back it leans while shut, in degrees. 0 is upright
 * @param opens   how far it turns from there, in degrees
 * @param seconds how long that takes
 * @param half    half its width
 * @param length  from the hinge to its other edge
 * @param aisle   the floor space inside, up to the roof
 * @param whole   whether that is one room with all the seats, the driver's too. People can then get up and walk about at any
 *                time, and work the ramp on the way
 */
public record RampSpec(Vec3 hinge, double leans, double opens, double seconds, double half, double length, Box aisle, boolean whole) {

    /** A door that stands upright and shuts off a low room of its own. */
    public RampSpec(Vec3 hinge, double opens, double seconds, double half, double length, Box aisle) {
        this(hinge, 0, opens, seconds, half, length, aisle, false);
    }

    /** Whoever is taller than this has to stoop under a lower roof. */
    private static final double TALL = 1.8;

    /** How far a foot can be below the floor and still step up on it. */
    private static final double STEP = 0.65;
    private static final double DOORSTEP = 0.05;
    /** Longer than any room. */
    private static final double FARTHEST_BACK = 30;
    /** The furthest a wall can move past somebody inside within a tick. */
    private static final double THROWN = 3.0;

    /**
     * Where somebody on foot ends up.
     *
     * @param inside whether they are in the vehicle and so move with it
     */
    public record Footing(Vec3 feet, boolean inside) {
    }

    /** How far along a line it meets the ramp, or infinity. */
    public double struck(Vec3 from, Vec3 toward, boolean down) {
        double turn = Math.toRadians(leans + (down ? opens : 0));
        return new Box(-half, 0, -0.16, half, length, 0.06).enteredAt(turned(from.sub(hinge), turn), turned(toward, turn));
    }

    private static Vec3 turned(Vec3 v, double by) {
        return new Vec3(v.x(), v.y() * Math.cos(by) - v.z() * Math.sin(by), v.y() * Math.sin(by) + v.z() * Math.cos(by));
    }

    /** The hole it leaves when it is down. */
    public Box doorway() {
        return new Box(-half, hinge.y(), hinge.z() - 0.16, half, Math.min(hinge.y() + length, aisle.maxY()), hinge.z() + 0.06);
    }

    /** How steeply it falls toward its end while it is down, in radians. */
    public double slope() {
        return Math.toRadians(leans + opens - 90);
    }

    /** How far a camera can go back from somebody's eyes before it leaves the room. */
    public double lookBack(Vec3 eyes, Vec3 way) {
        double wide = aisle.maxX() + 0.25;
        Box room = new Box(-wide, aisle.minY() + 0.15, aisle.minZ() - 1, wide, aisle.maxY() - 0.12, aisle.maxZ() + 0.3);
        // From outside, looking the other way, it meets the same wall
        return Math.max(0, FARTHEST_BACK - room.enteredAt(eyes.add(way.scale(FARTHEST_BACK)), way.scale(-1)));
    }

    /** Whether a seat can only be reached through here. */
    public boolean leadsTo(SeatSpec seat) {
        return seat.exit().z() < hinge.z();
    }

    /**
     * Keeps someone between the walls inside, or on top of the ramp.
     *
     * @param feet in the vehicle's space
     * @return null if they are doing neither, so that the hull should push them out as usual
     */
    public Footing walk(Vec3 feet, double radius, double height, boolean down) {
        return walk(feet, radius, height, down, false);
    }

    /**
     * The same, for somebody who may have been inside a moment ago. However hard the vehicle was thrown about since, they
     * are still between its walls, unless they have gone out by the open ramp.
     */
    public Footing walk(Vec3 feet, double radius, double height, boolean down, boolean wasInside) {
        double thrown = wasInside ? THROWN : 0;
        double side = aisle.maxX() - radius;
        boolean between = Math.abs(feet.x()) < side + (feet.z() > aisle.minZ() ? radius + thrown : DOORSTEP);
        double edge = aisle.minZ() - (down ? radius + DOORSTEP : thrown);
        if (between && feet.z() > edge && feet.z() < aisle.maxZ() + radius + thrown
                && feet.y() > aisle.minY() - STEP - thrown && feet.y() < aisle.maxY() - 0.3 + thrown) {
            double z = Math.min(feet.z(), aisle.maxZ() - radius);
            return new Footing(new Vec3(Math.clamp(feet.x(), -side, side),
                    Math.clamp(feet.y(), aisle.minY(), Math.max(aisle.minY(), aisle.maxY() - height)),
                    down ? z : Math.max(z, aisle.minZ() + radius)), true);
        }
        double slope = slope();
        double out = hinge.z() - feet.z();
        if (!down || Math.abs(feet.x()) > half + radius / 2 || out < 0 || out > length * Math.cos(slope)) {
            return null;
        }
        double top = hinge.y() - out * Math.tan(slope);
        return feet.y() < top && feet.y() > top - STEP ? new Footing(new Vec3(feet.x(), top, feet.z()), false) : null;
    }

    /** Whether somebody here has to stoop: inside, or coming up to the doorway. */
    public boolean isLow(Vec3 feet, boolean down, double give) {
        return aisle.maxY() - aisle.minY() < TALL && isIn(feet, down, give);
    }

    /**
     * Whether somebody is inside, or coming up to the doorway.
     *
     * @param give for when it is not known exactly where they are
     */
    public boolean isIn(Vec3 feet, boolean down, double give) {
        return Math.abs(feet.x()) < aisle.maxX() + give && feet.z() < aisle.maxZ() + give
                && feet.z() > aisle.minZ() - give - (down ? 0.9 : 0)
                && feet.y() > aisle.minY() - STEP && feet.y() < aisle.maxY() - 0.3;
    }
}
