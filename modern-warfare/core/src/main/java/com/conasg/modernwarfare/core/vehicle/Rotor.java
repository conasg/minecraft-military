package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * A helicopter's rotor, and the steady hand that flies it. The pilot asks for a speed, a climb and a turn; this tips
 * the machine to get them and brings it to a hover when nothing is asked. Everything it does comes from lift along
 * the rotor's axis, so a machine on its side or with a slow rotor falls.
 */
final class Rotor {

    /** The rotor lifts with the square of its speed. Below this share it is not worth steering by. */
    private static final double LIMP = 0.35;
    /** Without an engine, holding it up costs this much of the rotor's speed each second... */
    private static final double SPENT = 0.2;
    /** ...and falling this fast gives it back. */
    private static final double WINDMILL = 7.0;
    /** How hard it corrects its speed and height, per second. */
    private static final double CORRECTS = 0.75;
    private static final double LEVELS = 2.2;
    private static final double HOLDS = 2.0;
    /** What already slows its rocking in the air, apart from the pilot. */
    private static final double CALM = 1.2;
    private static final double STEEPEST_BANK = Math.toRadians(42);
    private static final double UPRIGHT = 7.0;
    private static final double STEADY = 3.6;
    private static final double TURNS_IN = 3.0;
    /** How the body spins against the rotor once nothing holds it, radians per second squared. */
    private static final double TORQUE = 5.0;
    /** The tail fin steers it into the wind, and does more the faster it goes. */
    private static final double FIN = 0.10;
    /** The air's drag from ahead, from the side and from below, for each block of speed squared. */
    private static final Vec3 DRAG = new Vec3(0.016, 0.012, 0.0032);

    /** How much more it lifts for the same power once it moves, and how fast that is, in blocks per second. */
    private static final double BITES = 0.4;
    private static final double BITES_AT = 24;

    private final RotorSpec spec;
    private final double top;
    private double revs;
    private double load;
    private boolean broken;
    private boolean tailBroken;
    /** The height it keeps while nobody asks it to climb or sink. */
    private double keeps = Double.NaN;

    Rotor(RotorSpec spec, double top) {
        this.spec = spec;
        this.top = top;
    }

    /** From 0, still, to 1. */
    double revs() {
        return revs;
    }

    void setRevs(double value) {
        revs = Vec3.clamp(value, 0, 1);
    }

    /** How hard it lifts, 1 being as much as the machine weighs. */
    double load() {
        return load;
    }

    void lose(boolean main, boolean tail) {
        broken = main;
        tailBroken = tail && !spec.tandem();
    }

    /** The rotor speeds up or slows down, one tick at a time. This goes on in every game that sees it. */
    void spin(boolean running, VehicleState state) {
        if (broken) {
            revs = 0;
        } else if (running) {
            revs = Math.min(1, revs + 0.05 / spec.spinUp());
        } else {
            double wind = Vec3.clamp(-state.velocity().y() / WINDMILL, 0, 1.4) * SPENT;
            double slows = revs > LIMP ? 0.015 + SPENT * Math.abs(state.throttle()) : 0.06;
            revs = Vec3.clamp(revs + (wind - slows) * 0.05, 0, 1);
        }
    }

    /** What the rotor and the air do to it in a moment: a change of speed, and a change of spin. */
    record Moment(Vec3 push, Vec3 twist) {
    }

    Moment fly(DriverInput input, VehicleState now, boolean grounded, double power, double dt) {
        Vec3 up = now.up();
        Vec3 ahead = now.forward().horizontalUnit();
        Vec3 left = Vec3.UP.cross(ahead);
        Vec3 v = now.velocity();
        Vec3 spin = now.spin();
        double grip = revs * revs;
        boolean gliding = power <= 0;
        double speed = v.dot(ahead);
        double turning = spin.dot(up);

        Vec3 air = now.rotation().inverse().rotate(v);
        Vec3 push = now.rotation().rotate(new Vec3(drag(air.x(), DRAG.x()), drag(air.y(), DRAG.y()), drag(air.z(), DRAG.z())));
        Vec3 twist = grounded ? Vec3.ZERO : up.scale(FIN * v.dot(left) * Math.abs(speed) / 10);

        boolean parked = grounded && input.climb() <= 0;
        double g = VehicleBody.GRAVITY;
        double wantTurn = input.steer() * spec.turning() / (1 + Math.max(0, speed) / 30);
        double wantAhead = input.throttle() * (input.throttle() > 0 ? top : spec.sideways());
        double wantAside = input.slide() * spec.sideways();
        double most = g * Math.tan(spec.lean());
        double toward = Vec3.clamp((wantAhead - speed) * CORRECTS, -most, most) + lost(wantAhead, DRAG.z());
        double aside = Vec3.clamp((wantAside - v.dot(left)) * CORRECTS, -most, most) + lost(wantAside, DRAG.x())
                + speed * turning;
        double bank = g * Math.tan(STEEPEST_BANK);
        Vec3 wanted = parked ? Vec3.UP
                : Vec3.UP.scale(g).add(ahead.scale(toward)).add(left.scale(Vec3.clamp(aside, -bank, bank))).normalize();

        // Without an engine the pilot saves the rotor by coming down, and spends it to land softly
        double climb = input.climb() * spec.climb();
        if (gliding && input.climb() <= 0) {
            climb = -WINDMILL * (input.climb() < 0 ? 1.5 : 1);
        } else if (gliding) {
            climb = -1.5;
        }
        if (input.climb() != 0 || gliding || grounded) {
            keeps = Double.NaN;
        } else if (!Double.isNaN(keeps)) {
            climb = Vec3.clamp((keeps - now.position().y()) * HOLDS, -spec.climb() / 2, spec.climb() / 2);
        } else if (Math.abs(v.y()) < 1) {
            keeps = now.position().y(); // it has stopped climbing
        }
        double lifts = g + Vec3.clamp((climb - v.y()) * LEVELS, -g * 0.55, g);
        double strongest = spec.lift() * g * (gliding ? 1 : strength(power, v));
        double want = parked ? 0 : Vec3.clamp(lifts / Math.max(0.35, up.y()), 0, strongest);
        load += (want / g - load) * Math.min(1, dt * 7);
        push = push.add(up.scale(load * g * grip));

        if (revs > LIMP && !parked) {
            Vec3 across = spin.sub(up.scale(turning));
            // Banked in a turn it has to keep rolling and pitching a little to stay banked
            Vec3 rolling = Vec3.UP.sub(up.scale(up.y())).scale(turning);
            twist = twist.add(up.cross(wanted).scale(UPRIGHT * grip)).sub(across.sub(rolling).scale(STEADY * grip))
                    .add(rolling.scale(CALM * grip));
            if (!tailBroken) {
                twist = twist.add(up.scale((wantTurn - turning) * TURNS_IN * grip));
            }
        }
        if (tailBroken && !grounded) {
            twist = twist.add(up.scale(TORQUE * load * grip * (gliding ? 0 : 1)));
        }
        return new Moment(push.scale(dt), twist.scale(dt));
    }

    /**
     * What damaged engines still lift, 1 being all of it. Moving ahead helps a rotor, so one too weak to hover may still
     * fly home, and otherwise it sinks until the air it falls through makes up the rest.
     */
    private double strength(double power, Vec3 v) {
        double moving = 1 + BITES * Math.min(1, v.horizontalLength() / BITES_AT);
        double sinking = Vec3.clamp(-v.y() / WINDMILL, 0, 1) / spec.lift();
        return Math.min(1, Math.pow(power, 2.0 / 3) * moving + sinking);
    }

    private static double drag(double speed, double much) {
        return -much * speed * Math.abs(speed);
    }

    /** What the air takes at a speed, to be made up for. */
    private static double lost(double speed, double much) {
        return much * speed * Math.abs(speed);
    }
}
