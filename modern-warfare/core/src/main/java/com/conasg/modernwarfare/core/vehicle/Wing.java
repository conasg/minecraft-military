package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * A plane's wings, engine and wheels that fold away, and the computer that flies it. The pilot looks where they want to
 * go; this banks and pulls until the plane flies that way. All it has to do it with is lift, which goes with the square
 * of the speed, so a slow plane turns little and a very slow one sinks whatever the pilot does.
 */
final class Wing {

    /** The wings still lift a little with the nose this far below the way it flies, radians. */
    private static final double CAMBER = Math.toRadians(3);
    private static final double PUSHES = 1.2;
    /** What lifting as hard as the wings can costs, as a share of the lift. */
    private static final double LIFT_COSTS = 0.2;
    private static final double GEAR_DRAG = 0.0014;
    private static final double BRAKE_DRAG = 0.0042;
    /** Air met from the side and from below, on a plane that is not flying straight. */
    private static final double SIDE_DRAG = 0.012;
    private static final double BELLY_DRAG = 0.010;

    /** How eagerly it turns toward where the pilot looks, per second. */
    private static final double EAGER = 1.7;
    /** It rolls no further than it needs to turn, and never upside down unless told to. */
    private static final double LEAST_UP = 0.35;
    private static final double POINTS = 8.0;
    private static final double ROLLS = 3.6;
    private static final double STEADY = 9.0;
    /** The controls work fully from this share of its slowest flying speed. */
    private static final double BITES = 0.85;
    /** How the fin and tail turn the nose into the wind whatever the pilot does. */
    private static final double FIN = 0.010;
    /** With wheels on the ground the nose must not go so high that the tail scrapes. */
    private static final double TAIL_CLEAR = Math.toRadians(11);
    private static final double LOOKS_UP = Math.toRadians(1.5);

    private static final double IDLE = 0.25;
    private static final double SPOOLS = 1.7;
    /** The longer, the longer a turbine whines on after it was switched off: twice this many seconds from idling. */
    private static final double COASTS = 9;
    private static final double LEVER = 0.65;
    /** The lever rests at the stop this many ticks before it goes on into the afterburner. */
    private static final int STOPS_FOR = 8;
    /** A helpful ground crew pushes it back at this speed. */
    private static final double PUSHED_BACK = 2.0;
    private static final double ROLL_OFF = 14.0;
    /** What is left of the pilot's grip on it with one wing. */
    private static final double ONE_WING = 0.25;

    /** With all the engines on one side stopped, the share of its roll that goes on holding that wing up. */
    private static final double DEAD_SIDE = 0.5;
    /** And how far the nose then hangs over to that side, radians. */
    private static final double CRABS = Math.toRadians(4);
    /** That is at low speed. The faster it flies, the more the fin does about it. */
    private static final double FIN_HELPS = 1.7;

    /** It starts to roll out of a turn early enough to be level when it gets there. The rest is for getting the roll going. */
    private static final double ROLLS_OUT = 0.35;
    /** A guarded plane keeps this much more than its slowest speed, and gives up climbing to get back to it, per second. */
    private static final double KEEPS = 1.45;
    private static final double SAVES = 0.7;
    /** How hard it pulls up at most, beyond holding itself up. The rest is for turning. */
    private static final double CLIMBS_AT = 0.4;
    /** But the pilot can still flare with the wheels down, or glide without engines. */
    private static final double MOST_DOWN = Math.toRadians(9);
    private static final double FLARES = Math.toRadians(1);

    private final WingSpec spec;
    private double lever;
    private int atStop;
    private boolean braking;
    private double revs;
    private double gear = 1;
    private boolean wheelsWanted = true;
    private boolean leftLost;
    private boolean rightLost;
    private double lopsided;
    private double load;
    private double nose;

    Wing(WingSpec spec) {
        this.spec = spec;
    }

    /** From 0, stopped, through a quarter when idling, to 1. */
    double revs() {
        return revs;
    }

    void setRevs(double value) {
        revs = Vec3.clamp(value, 0, 1);
    }

    /** Where the throttle stands, or -1 with it closed and the brakes out. This is what other games hear of. */
    double throttle() {
        return braking ? -1 : lever;
    }

    void setThrottle(double value) {
        braking = value < 0;
        lever = Vec3.clamp(value, 0, 1);
    }

    /** From 0, folded away, to 1. */
    double gear() {
        return gear;
    }

    void setGear(double value) {
        gear = Vec3.clamp(value, 0, 1);
    }

    void wantWheels(boolean down) {
        wheelsWanted = down;
    }

    boolean standsOnWheels() {
        return gear > 0.97;
    }

    /** How hard the wings lift, 1 being as much as it weighs. */
    double load() {
        return load;
    }

    /** How far the nose points above the way it flies, radians. */
    double nose() {
        return nose;
    }

    void lose(boolean left, boolean right) {
        leftLost = left;
        rightLost = right;
    }

    void pullUnevenly(double value) {
        lopsided = value;
    }

    /** How much the engines that are left pull it round toward the dead ones now, from -1, to the left, to 1. */
    private double drag(double power, double bears) {
        return power <= 0 ? 0 : lopsided * push(1) / spec.wet() * Math.min(1, FIN_HELPS / Math.sqrt(Math.max(bears, 1e-3)));
    }

    /** How fast a turbine that was switched off slows down. With nothing but air to stop it, it takes its time. */
    private double coast() {
        return 0.004 + Math.min(revs, IDLE) / COASTS + Math.max(0, revs - IDLE) * 0.35;
    }

    /** The engine and the wheels move on by a tick, in every game that sees it. */
    void work(boolean running) {
        double wanted = running ? IDLE + (1 - IDLE) * Math.min(1, lever / WingSpec.DRY) : 0;
        double rise = revs < IDLE ? IDLE / spec.start() : (1 - IDLE) / SPOOLS;
        double fall = running ? 1 / SPOOLS : spec.hasTurbines() ? coast() : 1 / (SPOOLS * 3);
        revs += Vec3.clamp(wanted - revs, -0.05 * fall, 0.05 * rise);
        double step = 0.05 / spec.gear();
        gear = Vec3.clamp(gear + (wheelsWanted ? step : -step), 0, 1);
    }

    /** The pilot's hand on the throttle, for a tick. */
    void hold(DriverInput input) {
        braking = false;
        if (input.throttle() > 0) {
            boolean below = lever < WingSpec.DRY;
            lever = Math.min(spec.isJet() ? 1 : WingSpec.DRY, lever + 0.05 * LEVER);
            if (below && lever >= WingSpec.DRY) {
                atStop = STOPS_FOR;
            }
            if (atStop > 0) {
                atStop--;
                lever = WingSpec.DRY;
            }
        } else if (input.throttle() < 0) {
            lever = Math.max(0, lever - 0.05 * LEVER * 1.4);
            braking = lever == 0;
        }
    }

    /** What the wheels are told: rolling freely under power, braked, or held. */
    DriverInput onWheels(DriverInput input) {
        return new DriverInput(lever > 0.03 ? 1 : braking ? -1 : 0, input.steer(), input.handbrake());
    }

    private double push(double power) {
        double dry = Math.pow(Math.max(0, revs - IDLE) / (1 - IDLE), 1.3) * spec.dry();
        double wet = revs > 0.95 ? Math.max(0, lever - WingSpec.DRY) / (1 - WingSpec.DRY) * (spec.wet() - spec.dry()) : 0;
        return (dry + wet) * power;
    }

    /** How well the wings lift at an angle to the air, 1 being the best they can. Past that they let go. */
    private double lift(double angle) {
        double best = spec.steepest();
        if (angle > best) {
            double beyond = (angle - best) / Math.toRadians(35);
            return Math.max(0, 1 - 0.7 * Math.min(1, beyond) - Math.max(0, angle - Math.toRadians(60)));
        }
        return Math.max(angle < -best ? -0.3 : -0.7, (angle + CAMBER) / (best + CAMBER));
    }

    /** What the engine and the air do to it in a moment: a change of speed, and a change of spin. */
    Rotor.Moment fly(DriverInput input, VehicleState now, boolean grounded, double power, double dt) {
        Vec3 ahead = now.forward();
        Vec3 up = now.up();
        Vec3 left = now.rotation().rotate(new Vec3(1, 0, 0));
        Vec3 v = now.velocity();
        double speed = v.length();
        Vec3 push = ahead.scale(push(power));
        if (grounded && braking && v.dot(ahead) < 0.5 && v.dot(ahead) > -PUSHED_BACK) {
            push = push.sub(ahead.scale(3));
        }
        if (speed < 1) {
            load = 0;
            nose = 0;
            return new Rotor.Moment(push.scale(dt), Vec3.ZERO);
        }
        Vec3 way = v.scale(1 / speed);
        Vec3 air = now.rotation().inverse().rotate(v);
        nose = Math.atan2(-air.y(), Math.max(1e-3, Math.hypot(air.z(), air.x())) * (air.z() < 0 ? -1 : 1));
        double wings = (leftLost ? 0 : 0.5) + (rightLost ? 0 : 0.5);
        double g = VehicleBody.GRAVITY;
        double bears = Math.pow(speed / spec.slowest(), 2);
        double held = lift(nose);
        load = bears * held * wings;
        Vec3 lifts = way.cross(left);
        lifts = lifts.length() < 0.05 ? up : lifts.normalize();
        push = push.add(lifts.scale(load * g));

        double slows = (spec.drag() + gear * GEAR_DRAG + (braking ? BRAKE_DRAG : 0)) * speed * speed + LIFT_COSTS * held * held * bears * g * wings;
        push = push.sub(way.scale(slows)).sub(left.scale(SIDE_DRAG * air.x() * Math.abs(air.x())))
                .sub(up.scale(BELLY_DRAG * (nose > spec.steepest() || wings < 1 ? air.y() * Math.abs(air.y()) : 0)));

        double bite = Math.min(1, Math.pow(speed / (spec.slowest() * BITES), 2)) * (wings < 1 ? ONE_WING : 1);
        // The computer makes up for the fin as long as it has the controls to do it with
        Vec3 twist = ahead.cross(way).scale(FIN * speed * speed / (1 + speed / 30) * (1 - 0.9 * bite));
        if (leftLost != rightLost) {
            // The wing that is left rolls it over, and nothing the pilot does is enough
            twist = twist.add(ahead.scale((leftLost ? -1 : 1) * ROLL_OFF * Math.min(3, Math.abs(load) + 0.5)));
        }
        if (wings > 0) {
            double spare = push(power) - slows;
            Vec3 steers = grounded ? raise(input, now, way, bears) : steer(input, now, way, speed, bears, lifts, drag(power, bears), spare);
            twist = twist.add(steers.scale(bite));
        }
        return new Rotor.Moment(push.scale(dt), twist.scale(dt));
    }

    /** Rolling along the ground, the pilot can only lift the nose or hold it down. */
    private Vec3 raise(DriverInput input, VehicleState now, Vec3 way, double bears) {
        Vec3 left = now.rotation().rotate(new Vec3(1, 0, 0));
        double turning = now.spin().dot(left);
        double looks = input.aim().lengthSq() == 0 ? 0 : Math.asin(Vec3.clamp(input.aim().normalize().y(), -1, 1));
        if (looks < LOOKS_UP || bears < 1 || braking || way.dot(now.forward()) < 0) {
            return left.scale(-turning * STEADY * 0.4);
        }
        double wanted = Math.min(TAIL_CLEAR, Math.max(looks, (spec.steepest() + CAMBER) * 1.15 / bears - CAMBER));
        double raised = Math.asin(Vec3.clamp(now.forward().y(), -1, 1));
        // Turning about its left side by the right-hand rule puts the nose down
        double rate = Vec3.clamp((wanted - raised) * 2.5, -0.5, 0.5);
        return left.scale((-rate - turning) * STEADY);
    }

    /** In the air it banks toward where the pilot looks, and pulls. */
    private Vec3 steer(DriverInput input, VehicleState now, Vec3 way, double speed, double bears, Vec3 lifts, double drag, double spare) {
        Vec3 ahead = now.forward();
        Vec3 up = now.up();
        double g = VehicleBody.GRAVITY;
        Vec3 aim = input.aim().lengthSq() == 0 ? glide(way) : guard(input.aim().normalize(), speed, spare);
        // Which way is up for the bank: the sky, or in a climb straight up, whatever is overhead now
        Vec3 high = Vec3.UP.sub(way.scale(way.y()));
        double flat = Vec3.clamp((high.length() - 0.12) / 0.2, 0, 1);
        Vec3 roof = up.sub(way.scale(way.dot(up)));
        high = (high.length() < 1e-6 ? Vec3.ZERO : high.normalize().scale(flat)).add(roof.scale(1 - flat)).normalize();
        Vec3 aside = high.cross(way);

        Vec3 toward = aim.sub(way.scale(aim.dot(way)));
        double off = Math.acos(Vec3.clamp(aim.dot(way), -1, 1));
        toward = toward.length() < 1e-6 ? Vec3.ZERO : toward.normalize().scale(off);
        double most = Math.min(spec.pull(), bears) * g;
        double rises = toward.dot(high);
        double comesRound = toward.dot(aside);
        double hardest = most;
        if (spec.guarded() && aim.horizontalLength() > 0.05 && way.horizontalLength() > 0.05) {
            // By the compass and the horizon. The short way over the sky would have it climb first and turn only then
            rises = Math.asin(Vec3.clamp(aim.y(), -1, 1)) - Math.asin(Vec3.clamp(way.y(), -1, 1));
            Vec3 level = way.horizontalUnit();
            Vec3 there = aim.horizontalUnit();
            comesRound = Math.atan2(there.dot(Vec3.UP.cross(level)), there.dot(level)) * way.horizontalLength();
            hardest = Math.min(most, g * (high.y() + CLIMBS_AT));
        }
        double climb = Vec3.clamp(rises * EAGER * speed + g * high.y(), -PUSHES * g, hardest);
        double across = comesRound * EAGER * speed;
        double left = Math.sqrt(Math.max(0, most * most - climb * climb));
        double turns = Math.sqrt(2 * ROLLS_OUT * spec.roll() * speed * Math.abs(comesRound) / g);
        left = Math.min(left, Math.tan(Math.min(turns, 1.5)) * Math.max(climb, LEAST_UP * g));
        across = Vec3.clamp(across, -left, left);

        double bank = Math.atan2(across, Math.max(climb, LEAST_UP * g));
        Vec3 roofWanted = high.scale(Math.cos(bank)).add(aside.scale(Math.sin(bank)));
        double rolling = Vec3.clamp(Math.atan2(ahead.dot(up.cross(roofWanted)), up.dot(roofWanted)) * ROLLS, -spec.roll(), spec.roll());
        if (input.steer() != 0) {
            rolling = -input.steer() * spec.roll();
        }
        rolling += drag * DEAD_SIDE * spec.roll();
        Vec3 wanted = high.scale(climb).add(aside.scale(across));
        double pull = Vec3.clamp(wanted.dot(lifts), -PUSHES * g, most);
        double angle = Vec3.clamp(pull / (g * bears), -0.6, 0.97) * (spec.steepest() + CAMBER) - CAMBER;
        Vec3 points = way.scale(Math.cos(angle)).add(lifts.scale(Math.sin(angle)))
                .add(way.cross(lifts).scale(Math.sin(drag * CRABS))).normalize();
        // Its path bends, and the nose has to come round with it
        Vec3 bends = lifts.scale(load * g).add(new Vec3(0, -g, 0));
        Vec3 turning = way.cross(bends).scale(1 / Math.max(speed, spec.slowest() / 2));
        Vec3 spin = ahead.cross(points).scale(POINTS).add(turning).add(ahead.scale(rolling));
        return spin.sub(now.spin()).scale(STEADY);
    }

    /**
     * Where a guarded plane goes when its pilot looks up too steeply: as far up as it can go and keep its speed.
     *
     * @param spare what the engines push beyond what the air takes now
     */
    private Vec3 guard(Vec3 aim, double speed, double spare) {
        if (!spec.guarded() || aim.horizontalLength() < 1e-6) {
            return aim;
        }
        double climbs = (spare + (speed - spec.slowest() * KEEPS) * SAVES) / VehicleBody.GRAVITY;
        double steepest = Math.max(standsOnWheels() ? -FLARES : -MOST_DOWN, Math.asin(Vec3.clamp(climbs, -1, 1)));
        if (Math.asin(Vec3.clamp(aim.y(), -1, 1)) <= steepest) {
            return aim;
        }
        return aim.horizontalUnit().scale(Math.cos(steepest)).add(0, Math.sin(steepest), 0);
    }

    /** With nobody flying it goes on the way it was, coming down gently. */
    private static Vec3 glide(Vec3 way) {
        Vec3 level = way.horizontalUnit();
        return new Vec3(level.x(), -0.14, level.z()).normalize();
    }
}
