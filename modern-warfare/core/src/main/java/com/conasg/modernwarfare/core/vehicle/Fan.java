package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * Flies a tail-sitter. It is told which way and how fast to go, and works out the push that takes. Slow, all of that has
 * to come from the fan, so the machine points its nose up. As it gets faster the wings carry more of it, and the fan is
 * left with less and less but the air to overcome, which tips the nose over by itself.
 */
final class Fan {

    private static final double LIMP = 0.5;
    /** How hard it corrects its speed, per second. */
    private static final double CORRECTS = 1.1;
    private static final double CLIMBS = 2.0;
    private static final double EAGER = 1.3;
    private static final double GAINS = 7.0;
    /** Seconds to go from hanging on the fan to lying on the wings, or back. */
    private static final double TIPS_OVER = 1.6;
    private static final double POINTS = 26.0;
    private static final double STEADY = 9.0;
    /** How fast it turns about itself while it hovers, radians per second. */
    private static final double SWIVELS = 1.3;
    /** Air met broadside. */
    private static final double SIDE_DRAG = 0.02;
    private static final double ONE_WING = 0.2;
    private static final double ROLL_OFF = 9.0;

    /** The most it is asked to turn at a time, in radians. */
    private static final double ASKS = 1.1;

    private final FanSpec spec;
    private double revs;
    private double push;
    private double onWings;
    private boolean broken;
    private boolean leftLost;
    private boolean rightLost;
    private Vec3 heading = Vec3.ZERO;

    Fan(FanSpec spec) {
        this.spec = spec;
    }

    double revs() {
        return revs;
    }

    void setRevs(double value) {
        revs = Vec3.clamp(value, 0, 1);
    }

    /** How hard the fan works, from 0 to 1. */
    double throttle() {
        return Vec3.clamp(push / spec.lift(), 0, 1);
    }

    /** From 0, hanging on its fan, to 1, flying on its wings. */
    double onWings() {
        return onWings;
    }

    /** Takes over from a flight that was saved, or that another game has worked out so far. */
    void resume(VehicleState now) {
        onWings = Vec3.clamp((now.velocity().length() - spec.slowest() / 2) / (spec.slowest() / 2), 0, 1) * Vec3.clamp(1.2 - now.up().y(), 0, 1);
        heading = Vec3.ZERO;
    }

    void lose(boolean fan, boolean left, boolean right) {
        broken = fan;
        leftLost = left;
        rightLost = right;
    }

    void spin(boolean running) {
        revs = broken ? 0 : Vec3.clamp(revs + (running ? 0.05 / spec.spinUp() : -0.05 / (spec.spinUp() * 2)), 0, 1);
    }

    /** @param input {@code aim} is the speed and way to go. Held by the handbrake it stands still, with its fan idling */
    Rotor.Moment fly(DriverInput input, VehicleState now, double power, double dt) {
        Vec3 nose = now.up();
        Vec3 belly = now.forward();
        Vec3 side = now.rotation().rotate(new Vec3(1, 0, 0));
        Vec3 v = now.velocity();
        double g = VehicleBody.GRAVITY;
        double speed = v.length();
        if (input.handbrake()) {
            push = 0;
            onWings = 0;
            heading = Vec3.ZERO;
            return new Rotor.Moment(Vec3.ZERO, Vec3.ZERO);
        }
        Vec3 goal = input.aim();
        boolean cruises = goal.horizontalLength() > spec.slowest() * 0.8;
        double ready = cruises ? Vec3.clamp((v.horizontalLength() - spec.slowest() * 0.5) / (spec.slowest() * 0.5), 0, 1) : 0;
        onWings += Vec3.clamp(ready - onWings, -dt / TIPS_OVER, dt / TIPS_OVER);

        Vec3 way = speed > 0.5 ? v.scale(1 / speed) : Vec3.UP;
        Vec3 hovers = hover(goal, v);
        Vec3 wanted = onWings > 0 ? hovers.lerp(cruise(goal, way, speed), onWings) : hovers;
        Vec3 drags = way.scale(spec.drag() * speed * speed);
        Vec3 need = wanted.add(0, g, 0).add(drags);

        // What the wings can take over: whatever pulls across the way it flies
        Vec3 across = need.sub(way.scale(need.dot(way)));
        double wings = (leftLost ? 0 : 0.5) + (rightLost ? 0 : 0.5);
        double most = 2.2 * g * Math.pow(speed / spec.slowest(), 2) * wings;
        double able = Math.min(1, most / Math.max(across.length(), 1e-3));
        double aligned = Vec3.clamp(nose.dot(way), 0, 1);
        double carried = able * aligned * aligned;
        Vec3 left = need.sub(across.scale(able * onWings));
        if (onWings > 0.5) {
            // Slowing down on its wings it only closes the throttle: the nose stays in front
            left = left.add(way.scale(Math.max(0, 0.6 - left.dot(way)) * (onWings - 0.5) * 2));
        }
        Vec3 points = left.length() < 0.1 ? nose : left.normalize();

        double strongest = spec.lift() * g * power * revs * revs;
        double wantsPush = Vec3.clamp(need.sub(across.scale(carried)).dot(nose), 0, strongest);
        push += (wantsPush / g - push) * Math.min(1, dt * 9);
        push = Math.min(push, strongest / g);

        Vec3 air = now.rotation().inverse().rotate(v);
        Vec3 force = nose.scale(push * g).add(across.scale(carried)).sub(drags)
                .sub(side.scale(SIDE_DRAG * air.x() * Math.abs(air.x()))).sub(belly.scale(SIDE_DRAG * air.z() * Math.abs(air.z()) * (1 - onWings)));

        Vec3 twist = Vec3.ZERO;
        double grip = Math.max(revs > LIMP && power > 0 ? 1 : 0, Math.min(1, Math.pow(speed / spec.slowest(), 2)));
        if (leftLost != rightLost) {
            twist = nose.scale((leftLost ? 1 : -1) * ROLL_OFF * Math.min(1.5, speed / spec.slowest()));
            grip *= onWings > 0.3 ? ONE_WING : 1;
        }
        if (grip > 0) {
            Vec3 down = across.length() < 0.1 ? belly : across.normalize().scale(-1);
            Vec3 faces = heading(goal, belly, dt).lerp(down, onWings);
            twist = twist.add(turn(points, faces, nose, belly, side).scale(POINTS).sub(now.spin().scale(STEADY)).scale(grip));
        }
        return new Rotor.Moment(force.scale(dt), twist.scale(dt));
    }

    /** The change of speed to ask for while it hangs on its fan. */
    private Vec3 hover(Vec3 goal, Vec3 v) {
        double most = VehicleBody.GRAVITY * Math.tan(spec.lean());
        Vec3 level = goal.withY(0).sub(v.withY(0)).scale(CORRECTS);
        double much = level.length();
        level = much > most ? level.scale(most / much) : level;
        double lifts = Vec3.clamp((goal.y() - v.y()) * CLIMBS, -VehicleBody.GRAVITY * 0.5, VehicleBody.GRAVITY * 0.35);
        return level.withY(lifts);
    }

    /** And on its wings, where it has to bend its path round. */
    private Vec3 cruise(Vec3 goal, Vec3 way, double speed) {
        double wants = goal.length();
        if (wants < 1e-3) {
            return Vec3.ZERO;
        }
        Vec3 there = beside(goal, way).scale(1 / wants);
        double off = Math.acos(Vec3.clamp(there.dot(way), -1, 1));
        Vec3 round = there.sub(way.scale(there.dot(way)));
        round = round.length() < 1e-3 ? off < 1 ? Vec3.ZERO : way.cross(Vec3.UP).normalize() : round.normalize();
        double bends = Math.min(spec.turn(), off * EAGER * speed);
        return round.scale(bends).add(way.scale(Vec3.clamp((wants - speed) * CORRECTS, -GAINS, GAINS)));
    }

    /** Sent back the way it came, it turns about on the level: straight there would be over the top, or into the ground. */
    private static Vec3 beside(Vec3 goal, Vec3 way) {
        if (way.horizontalLength() < 0.3 || goal.horizontalLength() < 1e-3) {
            return goal;
        }
        Vec3 now = way.horizontalUnit();
        Vec3 then = goal.horizontalUnit();
        if (now.dot(then) > Math.cos(ASKS)) {
            return goal;
        }
        // Exactly behind, one side is as good as the other
        double side = now.cross(then).y() < 0 ? -1 : 1;
        return now.rotateAroundAxis(Vec3.UP, side * ASKS).scale(goal.horizontalLength()).withY(goal.y());
    }

    /** Hovering, it brings its belly round to the way it goes, no faster than people can follow. */
    private Vec3 heading(Vec3 goal, Vec3 belly, double dt) {
        if (heading.lengthSq() == 0) {
            heading = belly.horizontalLength() < 0.05 ? new Vec3(0, 0, 1) : belly.horizontalUnit();
        }
        if (goal.horizontalLength() > 1.5) {
            heading = heading.rotateTowards(goal.horizontalUnit(), SWIVELS * dt).horizontalUnit();
        }
        return heading;
    }

    /** Which way to turn so that nose and belly point where they should, as an axis with its length the angle. */
    private static Vec3 turn(Vec3 points, Vec3 faces, Vec3 nose, Vec3 belly, Vec3 side) {
        Vec3 front = faces.sub(points.scale(faces.dot(points)));
        if (front.length() < 1e-3) {
            return nose.cross(points);
        }
        front = front.normalize();
        Vec3 left = points.cross(front);
        return nose.cross(points).add(belly.cross(front)).add(side.cross(left)).scale(0.5);
    }
}
