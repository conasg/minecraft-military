package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * What the water does to a boat. Every bit of its bottom is held up by the water above it, so it bobs, heels and trims by
 * itself. With speed the water also strikes the keel from below, which lifts the hull until it skims along the top.
 */
final class Boat {

    private static final int ALONG = 7;
    /** What the keel, each edge of the bottom and each tube carry, for the same depth of water. */
    private static final double[] CARRIES = {1.0, 0.8, 1.8};
    /** Deeper than this it holds no more air. */
    private static final double DEEPEST = 0.9;
    /** How much of its push a tube without air still gives, and a wreck. */
    private static final double HOLED = 0.12;
    private static final double SUNK = 0.11;

    /** How the water slows its bobbing, going down and coming up. */
    private static final double SLAPS = 11;
    private static final double SUCKS = 7;
    /** How much each block of speed squared lifts a block of depth of the keel. */
    private static final double PLANES = 0.50;
    /** The faster it goes, the less it bounces. Without this it would hop along for ever after the first wave. */
    private static final double SETTLES = 0.8;
    private static final double KEEL_IN = 0.30;

    /** Hard to push sideways, but it does slide in a turn. */
    private static final double SLIDES = 2.3;
    /** The water it pushes ahead of itself is steepest at this speed, and it has to climb over that. */
    private static final double HUMP = 6.0;
    private static final double HUMP_WIDE = 2.6;
    private static final double HUMP_TAKES = 0.45;
    private static final double HUMP_LIFTS = 1.6;

    private static final double STEERS = 2.6;
    private static final double FOLLOWS = 0.03;
    private static final double LEANS = 0.75;
    private static final double MOST_LEAN = Math.toRadians(24);
    private static final double LEANS_BY = 46;
    private static final double TRIMS_BY = 260;
    /** What calms its rocking at rest, and what speed adds. */
    private static final double STEADY = 4.0;
    private static final double STEADIER = 12.0;

    /** A bit of the bottom, in the boat's space. */
    private record Cell(Vec3 at, double carries, int side) {
    }

    private final BoatSpec spec;
    private final VehicleSpec.Engine engine;
    private final List<Cell> cells = new ArrayList<>();
    private final double carried;
    private final double breadth;
    private boolean leftHoled;
    private boolean rightHoled;
    private boolean sunk;
    private double wet;
    private double gripping;

    Boat(BoatSpec spec, VehicleSpec vehicle) {
        this.spec = spec;
        this.engine = vehicle.engine();
        double middle = (spec.stern() + spec.bow()) / 2;
        for (int i = 0; i < ALONG; i++) {
            double z = spec.stern() + (spec.bow() - spec.stern()) * i / (ALONG - 1);
            double toBow = Math.max(0, (z - middle) / (spec.bow() - middle));
            double up = spec.rises() * toBow * toBow;
            double narrow = 1 - 0.65 * toBow * toBow;
            double much = i == 0 || i == ALONG - 1 ? 0.5 : 1;
            cells.add(new Cell(new Vec3(0, up, z), CARRIES[0] * much, 0));
            for (int side = 1; side >= -1; side -= 2) {
                cells.add(new Cell(new Vec3(side * spec.chine() * narrow, spec.chineUp() + up, z), CARRIES[1] * much, 0));
                cells.add(new Cell(new Vec3(side * spec.tube() * narrow, spec.tubeUp() + up * 0.8, z), CARRIES[2] * much, side));
            }
        }
        carried = cells.stream().mapToDouble(c -> c.carries * Math.max(0, spec.draught() - c.at.y())).sum();
        breadth = cells.stream().mapToDouble(Cell::carries).sum();
    }

    void hole(boolean left, boolean right, boolean everywhere) {
        leftHoled = left;
        rightHoled = right;
        sunk = everywhere;
    }

    /** How much of what floats it is in the water, 1 being as at rest. */
    double wet() {
        return wet;
    }

    /** How much of its propellers is in the water, from 0 to 1. */
    double gripping() {
        return gripping;
    }

    private double floats(Cell cell) {
        return sunk ? SUNK : (cell.side > 0 && leftHoled) || (cell.side < 0 && rightHoled) ? HOLED : 1;
    }

    void swim(VehicleBody body, DriverInput input, Water water, double steer, double power, double mass, double dt) {
        VehicleState now = body.now();
        Vec3 up = now.up();
        Vec3 ahead = now.forward().horizontalUnit();
        Vec3 left = Vec3.UP.cross(ahead);
        double speed = now.velocity().dot(ahead);
        double skims = speed > 0 ? PLANES * speed * speed / ALONG : 0;
        double borne = 0;
        for (Cell cell : cells) {
            Vec3 at = now.toWorld(cell.at);
            double depth = water.at(at.x(), at.z()) - at.y();
            if (depth <= 0) {
                continue;
            }
            double in = Math.min(depth, DEEPEST);
            double lift = VehicleBody.GRAVITY * cell.carries * in / carried * floats(cell);
            borne += lift;
            double rising = body.velocityAt(at).y();
            double calm = (rising < 0 ? SLAPS : SUCKS) * cell.carries / breadth * Math.min(1, depth / 0.2);
            if (cell.at.x() == 0 && !sunk) {
                lift += skims * Math.min(depth, KEEL_IN);
                calm += Math.max(0, speed) * SETTLES / ALONG * Math.min(1, depth / 0.08);
            }
            body.pushFor(new Vec3(0, (lift - calm * rising) * mass, 0), at, dt);
        }
        wet = Math.min(1, borne / VehicleBody.GRAVITY * 3);
        Vec3 screw = now.toWorld(spec.propeller());
        gripping = Vec3.clamp((water.at(screw.x(), screw.z()) - screw.y()) / 0.25, 0, 1);
        if (wet <= 0 && gripping <= 0) {
            return;
        }

        double held = Math.max(wet, 0.8 * gripping);
        double slows = -resists(speed) * wet - (sunk ? speed : 0);
        double pushes = sunk ? 0 : drive(input.throttle(), speed, wet) * power * gripping;
        Vec3 aside = left.scale(-now.velocity().dot(left) * SLIDES * held);
        body.pushAll(ahead.scale(slows + pushes).add(aside), dt);

        double turning = now.spin().dot(up);
        double g = VehicleBody.GRAVITY;
        // The leg of the motor steers even with the screw still, but not much
        double bites = sunk ? 0 : gripping * (input.throttle() == 0 ? 0.45 : 1) * (power > 0 ? 1 : 0.45);
        double way = speed < -0.5 || (input.throttle() < 0 && speed < 0.5) ? -1 : 1;
        double wanted = steer * way * spec.turning() * (0.22 * Math.abs(input.throttle()) + 0.95 * Math.abs(speed) / (Math.abs(speed) + 5))
                / (1 + Math.max(0, speed) / 34) * bites;
        double follows = FOLLOWS * now.velocity().dot(left) * Math.abs(speed) / 10;
        body.turnAll(up.scale(((wanted - turning) * STEERS + follows) * held), dt);
        if (sunk) {
            return;
        }

        double lean = Vec3.clamp(Math.atan(speed * turning / g) * LEANS, -MOST_LEAN, MOST_LEAN);
        double climbs = hump(speed) * HUMP_LIFTS * Math.max(0, input.throttle()) * power
                + (speed > 0 ? Math.min(1, speed * speed / (HUMP * HUMP * 4)) : 0);
        double nose = spec.trim() * climbs;
        // How far it leans to the left and how far its nose is up now
        double leaning = Math.asin(Vec3.clamp(up.dot(left), -1, 1));
        double nosing = Math.asin(Vec3.clamp(now.forward().y(), -1, 1));
        double skimming = speed > 0 ? Math.min(1, speed / 12) : 0;
        Vec3 sway = now.spin().sub(up.scale(turning));
        Vec3 twist = ahead.scale(-(lean - leaning) * LEANS_BY * skimming).add(left.scale(-Math.max(0, nose - nosing) * TRIMS_BY)).sub(sway.scale(STEADY + STEADIER * skimming));
        body.turnAll(twist.scale(wet), dt);
    }

    private static double hump(double speed) {
        double off = (speed - HUMP) / HUMP_WIDE;
        return Math.exp(-off * off);
    }

    /** How the water slows it, in blocks per second squared: little once it skims, and much while it ploughs. */
    private static double resists(double speed) {
        double fast = Math.abs(speed);
        return Math.signum(speed) * (0.35 * Math.min(fast, 5) + 1.9 * hump(fast) + 0.07 * fast);
    }

    /** The push of the screws. They always make up for the water, so the boat's top speed is the one in its spec. */
    private double drive(double asked, double speed, double wet) {
        double throttle = Vec3.clamp(asked, -1, 1);
        if (throttle == 0) {
            return 0;
        }
        if (throttle < 0 && speed > 0.5) {
            return throttle * engine.brakes();
        }
        double limit = throttle > 0 ? engine.topSpeed() : engine.reverse();
        double fast = Math.max(0, speed * Math.signum(throttle));
        double fade = Math.min(1, engine.power() / Math.max(fast, 0.1));
        double spare = engine.pull() * fade * (1 - HUMP_TAKES * hump(fast)) * Math.max(-0.5, 1 - Math.pow(fast / limit, 4));
        return throttle * (spare + wet * Math.abs(resists(fast)));
    }
}
