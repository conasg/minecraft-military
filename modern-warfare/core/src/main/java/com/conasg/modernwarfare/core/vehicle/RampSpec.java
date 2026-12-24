package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * A door at the back that folds down, and the room behind it that people can walk about in.
 *
 * @param hinge   its bottom edge
 * @param opens   how far it turns, in degrees
 * @param seconds how long that takes
 * @param half    half its width
 * @param length  from the hinge to its other edge
 * @param aisle   the floor space inside, up to the roof. Lower than a standing person
 */
public record RampSpec(Vec3 hinge, double opens, double seconds, double half, double length, Box aisle) {

    /** How far a foot can be below the floor and still step up on it. */
    private static final double STEP = 0.65;
    private static final double DOORSTEP = 0.05;

    /**
     * Where somebody on foot ends up.
     *
     * @param inside whether they are in the vehicle and so move with it
     */
    public record Footing(Vec3 feet, boolean inside) {
    }

    /** How far along a line it meets the ramp, or infinity. */
    public double struck(Vec3 from, Vec3 toward, boolean down) {
        double turn = down ? Math.toRadians(opens) : 0;
        return new Box(-half, 0, -0.16, half, length, 0.06).enteredAt(turned(from.sub(hinge), turn), turned(toward, turn));
    }

    private static Vec3 turned(Vec3 v, double by) {
        return new Vec3(v.x(), v.y() * Math.cos(by) - v.z() * Math.sin(by), v.y() * Math.sin(by) + v.z() * Math.cos(by));
    }

    /** The hole it leaves when it is down. */
    public Box doorway() {
        return new Box(-half, hinge.y(), hinge.z() - 0.16, half, hinge.y() + length, hinge.z() + 0.06);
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
        double side = aisle.maxX() - radius;
        boolean between = Math.abs(feet.x()) < side + (feet.z() > aisle.minZ() ? radius : DOORSTEP);
        double edge = aisle.minZ() - (down ? radius + DOORSTEP : 0);
        if (between && feet.z() > edge && feet.z() < aisle.maxZ() + radius
                && feet.y() > aisle.minY() - STEP && feet.y() < aisle.maxY() - 0.3) {
            double z = Math.min(feet.z(), aisle.maxZ() - radius);
            return new Footing(new Vec3(Math.clamp(feet.x(), -side, side),
                    Math.clamp(feet.y(), aisle.minY(), Math.max(aisle.minY(), aisle.maxY() - height)),
                    down ? z : Math.max(z, aisle.minZ() + radius)), true);
        }
        double slope = Math.toRadians(opens - 90);
        double out = hinge.z() - feet.z();
        if (!down || Math.abs(feet.x()) > half + radius / 2 || out < 0 || out > length * Math.cos(slope)) {
            return null;
        }
        double top = hinge.y() - out * Math.tan(slope);
        return feet.y() < top && feet.y() > top - STEP ? new Footing(new Vec3(feet.x(), top, feet.z()), false) : null;
    }

    /**
     * Whether somebody here has to stoop: inside, or coming up to the doorway.
     *
     * @param give for when it is not known exactly where they are
     */
    public boolean isLow(Vec3 feet, boolean down, double give) {
        return Math.abs(feet.x()) < aisle.maxX() + give && feet.z() < aisle.maxZ() + give
                && feet.z() > aisle.minZ() - give - (down ? 0.9 : 0)
                && feet.y() > aisle.minY() - STEP && feet.y() < aisle.maxY() - 0.3;
    }
}
