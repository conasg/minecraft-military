package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * A vehicle's body, carried on independently sprung wheels. Every push, from an engine to an explosion, is an
 * impulse at a point, so the springs answer all of them without being told what happened.
 */
public final class VehicleBody {

    /** Heavier than Earth's, to match how things fall in Minecraft. */
    public static final double GRAVITY = 18.0;
    private static final int STEPS = 10;
    /** Below this the tyres push from higher up than they touch, so that a tight turn does not tip it over. */
    private static final double STEADYING = 0.65;
    /** Block stairs rise at 0.71. Nosed up more than this it starts to lose its pull, so it cannot climb a cliff. */
    private static final double STEEP = 0.72;
    private static final double TOO_STEEP = 0.86;
    private static final double RIGHTING_SECONDS = 2.0;
    /** How much smaller a wheel is without its tyre, how much worse it holds, and how it drags. */
    public static final double TYRE = 0.17;
    /** What is this near the middle of an aircraft belongs to its body, not to a wing. */
    private static final double MIDDLE = 2.2;
    /** Hulls this close are touching, so that a pushed vehicle feels one that has already stopped against it. */
    private static final double SKIN = 0.05;
    /** With their middles this far apart in height, one vehicle is on top of the other. */
    private static final double STACKED = 0.75;
    /** How quickly another vehicle that is pushed along slows down, blocks per second squared. */
    private static final double DRAGGED = 7.0;
    private static final double RIM_GRIP = 0.5;
    private static final double RIM_DRAG = 4;
    /** How soon a tracked vehicle turns as fast as its driver asks. */
    private static final double SWING_SECONDS = 0.2;

    private final VehicleSpec spec;
    private final List<Vec3> hullPoints;
    private final Vec3 inertia;
    private final double[] compression;
    private final double[] support;
    /** What all the wheels' loads add up to. */
    private final double loads;
    private final Rotor rotor;
    private final Wing wing;
    private final Boat boat;
    private final Fan fan;

    private VehicleState state;
    private Vec3 centre;
    private Vec3 velocity;
    private Vec3 spin;
    private Quat rotation;
    private double steer;
    private double righting;
    private double knock;
    private int wheelsDown;
    /** The blocks around it, sorted by where they are. The ground stays the same through all steps of a tick. */
    private Ground indexed;
    private BoxIndex index;
    private double power = 1;
    private int bare;

    public VehicleBody(VehicleSpec spec, VehicleState state) {
        this.spec = spec;
        this.hullPoints = surfacePoints(spec.hull());
        Box b = spec.bounds();
        double x = b.maxX() - b.minX();
        double y = b.maxY() - b.minY();
        double z = b.maxZ() - b.minZ();
        this.inertia = new Vec3(y * y + z * z, x * x + z * z, x * x + y * y).scale(spec.mass() / 12);
        this.compression = new double[spec.wheels().size()];
        this.support = new double[compression.length];
        this.loads = spec.wheels().stream().mapToDouble(WheelSpec::load).sum();
        this.rotor = spec.rotor().map(r -> new Rotor(r, spec.engine().topSpeed())).orElse(null);
        this.wing = spec.wing().map(Wing::new).orElse(null);
        this.fan = spec.fan().map(Fan::new).orElse(null);
        this.boat = spec.boat().map(shape -> new Boat(shape, spec)).orElse(null);
        set(state);
    }

    public VehicleSpec spec() {
        return spec;
    }

    public VehicleState state() {
        return state;
    }

    /** Something it broke through took the rest of its speed. */
    public void slow(double keeps) {
        velocity = velocity.scale(keeps);
        spin = spin.scale(keeps);
        state = capture(state.throttle());
    }

    /** Puts it somewhere, whatever it was doing. Its wheels forget the ground they stood on before. */
    public void set(VehicleState next) {
        java.util.Arrays.fill(support, Double.NaN);
        state = next;
        rotation = next.rotation().normalize();
        centre = next.position().add(rotation.rotate(spec.balance()));
        velocity = next.velocity();
        spin = next.spin();
        steer = next.steer();
        if (wing != null) {
            wing.setThrottle(next.throttle());
        }
        if (fan != null) {
            fan.resume(next);
        }
    }

    /**
     * How damage changes the way it drives.
     *
     * @param enginePower 1 is all of it
     * @param flatWheels  one bit for each wheel without a tyre
     */
    public void handle(double enginePower, int flatWheels) {
        power = enginePower;
        bare = flatWheels;
    }

    /** Whether a helicopter has lost its main rotor, or the small one that keeps it from spinning. */
    public void loseRotors(boolean main, boolean tail) {
        if (rotor != null) {
            rotor.lose(main, tail);
        }
    }

    /** Whether a tail-sitter has lost its fan or its wings. */
    public void loseFan(boolean blades, boolean left, boolean right) {
        if (fan != null) {
            fan.lose(blades, left, right);
        }
    }

    /** From 0, hanging on its fan, to 1, flying on its wings. */
    public double onWings() {
        return fan == null ? 0 : fan.onWings();
    }

    /** How unevenly a plane's engines pull, as {@link VehicleDamage#lopsided} says. */
    public void pullUnevenly(double lopsided) {
        if (wing != null) {
            wing.pullUnevenly(lopsided);
        }
    }

    /** Whether a plane has lost its wings. */
    public void loseWings(boolean left, boolean right) {
        if (wing != null) {
            wing.lose(left, right);
        }
    }

    /** Whether the air is out of a boat's tubes, or it is a wreck that goes down. */
    public void hole(boolean left, boolean right, boolean everywhere) {
        if (boat != null) {
            boat.hole(left, right, everywhere);
        }
    }

    /** How much of a boat is in the water, from 0, in the air or on land, to 1. Only where its physics are run. */
    public double wet() {
        return boat == null ? 0 : boat.wet();
    }

    /**
     * One tick of an aircraft's engine and rotor speeding up or slowing down and its wheels folding, whoever is working
     * out where the vehicle goes.
     */
    public void turnRotor(boolean running) {
        if (rotor != null) {
            rotor.spin(running, state);
        }
        if (wing != null) {
            wing.work(running);
        }
        if (fan != null) {
            fan.spin(running);
        }
    }

    /** How fast the rotor or a plane's engine turns, from 0 to 1. */
    public double rotorSpeed() {
        return rotor != null ? rotor.revs() : fan != null ? fan.revs() : wing == null ? 0 : wing.revs();
    }

    public void setRotorSpeed(double value) {
        if (rotor != null) {
            rotor.setRevs(value);
        }
        if (wing != null) {
            wing.setRevs(value);
        }
        if (fan != null) {
            fan.setRevs(value);
        }
    }

    /** How far down a plane's wheels are, from 0 to 1. */
    public double gear() {
        return wing == null ? 1 : wing.gear();
    }

    /** Puts the wheels up or down at once. */
    public void setGear(boolean down) {
        if (wing != null) {
            wing.setGear(down ? 1 : 0);
            wing.wantWheels(down);
        }
    }

    /** Starts them folding, or coming down. */
    public void wantWheels(boolean down) {
        if (wing != null) {
            wing.wantWheels(down);
        }
    }

    /** How hard a plane's wings lift, 1 being as much as it weighs. */
    public double load() {
        return wing == null ? 1 : wing.load();
    }

    /** How far a plane's nose points above the way it flies, in radians. */
    public double noseAbovePath() {
        return wing == null ? 0 : wing.nose();
    }

    private static double radius(VehicleSpec spec, int i, int flatWheels) {
        WheelSpec wheel = spec.wheels().get(i);
        return spec.tracks().isEmpty() && (flatWheels & 1 << i) != 0 ? wheel.radius() - TYRE : wheel.radius();
    }

    /** How far each wheel is pressed in, from 0 hanging free. */
    public double compression(int wheel) {
        return compression[wheel];
    }

    public int wheelsDown() {
        return wheelsDown;
    }

    /** The hardest the hull was hit by the ground in the last tick, as a change of speed. */
    public double knock() {
        return knock;
    }

    /** Starts turning it back onto its wheels. */
    public void turnUpright() {
        righting = RIGHTING_SECONDS;
    }

    public boolean isOnItsSide() {
        return state.up().y() < 0.45;
    }

    /** Pushes at a point in the world, in kilogram blocks per second. */
    public void push(Vec3 impulse, Vec3 at) {
        velocity = velocity.add(impulse.scale(1 / spec.mass()));
        spin = spin.add(turnFrom(at.sub(centre).cross(impulse)));
        state = capture(state.throttle());
    }

    /** Moves on by one game tick. */
    public void tick(DriverInput input, Ground ground) {
        tick(input, ground, List.of());
    }

    /**
     * Moves on by one game tick among other vehicles.
     *
     * @param others copies of the vehicles close by, which this may run into. They move and are pushed as well, so
     *               that afterwards they show what this vehicle did to them
     */
    public void tick(DriverInput input, Ground ground, List<VehicleBody> others) {
        double dt = 0.05 / STEPS;
        knock = 0;
        double wantSteer = Vec3.clamp(input.steer(), -1, 1);
        double turn = spec.steering().rate() * 0.05 * (wantSteer * steer <= 0 ? 1.6 : 1);
        steer += Vec3.clamp(wantSteer - steer, -turn, turn);
        if (wing != null) {
            wing.hold(input);
        }
        for (int i = 0; i < STEPS; i++) {
            step(input, ground, dt);
            for (VehicleBody other : others) {
                if (righting <= 0) {
                    bump(other);
                }
                other.drift(dt);
            }
        }
        state = capture(fan != null ? fan.throttle() : wing != null ? wing.throttle() : rotor == null ? input.throttle() : Math.min(1, rotor.load() * rotor.revs() / spec.rotor().orElseThrow().lift()));
    }

    private VehicleState capture(double throttle) {
        return new VehicleState(centre.sub(rotation.rotate(spec.balance())), rotation, velocity, spin, steer,
                throttle);
    }

    private void step(DriverInput input, Ground ground, double dt) {
        Vec3 up = rotation.rotate(Vec3.UP);
        velocity = velocity.add(0, -GRAVITY * dt, 0);
        double depth = boat != null ? 0 : Vec3.clamp((ground.water() - (centre.y() - spec.balance().y())) / spec.wading(), 0, 2);
        velocity = velocity.scale(1 - (0.02 + 1.2 * depth) * dt);
        Vec3 turning = up.scale(spin.dot(up));
        double calm = (wheelsDown > 0 ? 3.0 : 1.2) + depth;
        spin = turning.scale(1 - (0.6 + depth) * dt).add(spin.sub(turning).scale(1 - calm * dt));

        if (righting > 0) {
            righting -= dt;
            if (up.y() > 0.97) {
                righting = 0;
            } else {
                Vec3 axis = up.cross(Vec3.UP);
                axis = axis.length() < 0.05 ? rotation.rotate(new Vec3(0, 0, 1)) : axis.normalize();
                spin = axis.scale(2.4);
                velocity = new Vec3(velocity.x() * 0.98, up.y() < 0.6 ? 0.8 : -0.5, velocity.z() * 0.98);
            }
        }

        if (rotor != null && righting <= 0) {
            Rotor.Moment moment = rotor.fly(input, capture(0), wheelsDown > 0, depth > 1 ? 0 : power, dt);
            velocity = velocity.add(moment.push());
            spin = spin.add(moment.twist());
        }
        if (wing != null && righting <= 0) {
            Rotor.Moment moment = wing.fly(input, capture(0), wheelsDown > 0, depth > 1 ? 0 : power, dt);
            velocity = velocity.add(moment.push());
            spin = spin.add(moment.twist());
        }
        if (fan != null && righting <= 0) {
            Rotor.Moment moment = fan.fly(input, capture(0), depth > 1 ? 0 : power, dt);
            velocity = velocity.add(moment.push());
            spin = spin.add(moment.twist());
        }
        if (boat != null && righting <= 0) {
            boat.swim(this, input, ground.surface(), steer, power, spec.mass(), dt);
        }
        if (boat != null || fan != null || (wing != null && !wing.standsOnWheels())) {
            wheelsDown = 0;
        } else {
            rollOnWheels(depth > 1 ? new DriverInput(0, input.steer(), input.handbrake()) : wing != null ? wing.onWheels(input) : input, ground, up, dt);
        }
        bump(ground);

        centre = centre.add(velocity.scale(dt));
        rotation = rotation.spun(spin, dt);
    }

    private void rollOnWheels(DriverInput input, Ground ground, Vec3 up, double dt) {
        // Every wheel is driven, so those in the air pass their share to the rest.
        double lent = Math.min(2.5, (double) spec.wheels().size() / Math.max(1, wheelsDown));
        wheelsDown = 0;
        VehicleSpec.Suspension s = spec.suspension();
        int count = spec.wheels().size();
        double omega = 2 * Math.PI * s.bounce();
        double speed = velocity.dot(rotation.rotate(new Vec3(0, 0, 1)));
        double angle = steer * spec.steering().angle() / (1 + Math.abs(speed) / spec.steering().steady());

        TrackSpec tracks = spec.tracks().orElse(null);
        Vec3 turning = tracks == null ? Vec3.ZERO : up.scale(spin.dot(up));
        double swing = tracks == null ? 0 : swing(tracks, input, speed, up) / count;
        double grip = tracks == null ? ground.grip() : 1 - (1 - ground.grip()) * tracks.softness();

        for (int i = 0; i < count; i++) {
            WheelSpec wheel = spec.wheels().get(i);
            double share = spec.mass() * wheel.load() / loads;
            double stiffness = share * omega * omega;
            double damper = 2 * s.damping() * share * omega;
            Vec3 hub = centre.add(rotation.rotate(wheel.hub().sub(spec.balance())));
            Vec3 heading = rotation.rotate(new Vec3(Math.sin(angle * wheel.steering()), 0,
                    Math.cos(angle * wheel.steering())));
            Vec3 flat = heading.horizontalUnit();
            boolean rim = (bare & 1 << i) != 0;
            double radius = radius(spec, i, bare);
            double bottom = hub.y() - radius;
            WheelSupport under = up.y() < 0.45 ? null
                    : WheelSupport.under(hub, flat, bottom + s.climb() + 0.2, s, ground);
            if (under == null || under.height() < bottom) {
                compression[i] = 0;
                support[i] = Double.NaN;
                continue;
            }
            // A ledge met side-on has no smooth way up, so limit how fast the ground can seem to rise.
            double before = Double.isNaN(support[i]) ? Math.min(under.height(), bottom + s.travel()) : support[i];
            double rise = (5 + 1.3 * Math.abs(speed)) * dt;
            support[i] = Math.min(under.height(), before + rise);
            double pressed = (support[i] - bottom) / up.y();
            compression[i] = Vec3.clamp(pressed, 0, s.travel());
            if (pressed <= 0) {
                continue;
            }
            wheelsDown++;

            Vec3 normal = new Vec3(-flat.x() * under.slope(), 1, -flat.z() * under.slope()).normalize();
            Vec3 touch = hub.add(up.scale(pressed - radius));
            Vec3 moving = velocityAt(touch);
            double closing = -moving.dot(normal);
            double load = stiffness * pressed + damper * closing;
            if (pressed > s.travel()) {
                load += stiffness * 5 * (pressed - s.travel());
            }
            load = Vec3.clamp(load, 0, share * GRAVITY * 5);
            pushFor(normal.scale(load), touch, dt);

            Vec3 along = heading.sub(normal.scale(heading.dot(normal))).normalize();
            Vec3 across = normal.cross(along);
            Vec3 high = touch.add(up.scale(centre.sub(touch).dot(up) * STEADYING));
            // A track is meant to scrub sideways as it turns, so only sliding bodily counts against it
            moving = velocityAt(high).sub(turning.cross(high.sub(centre)));
            double hold = spec.grip() * grip * Math.max(load, share * GRAVITY * 0.3) * (rim ? RIM_GRIP : 1);
            double wanted = tracks != null && rim ? 0 : drive(input, along, speed, spec.mass() * wheel.drive() * lent);
            double stopping = (braking(input, speed) + (rim ? RIM_DRAG : 0)) * share;
            double roll = moving.dot(along);
            wanted -= Vec3.clamp(roll * share * 0.5 / dt, -stopping, stopping);
            if (tracks != null && !rim) {
                wanted -= TrackSpec.side(i) * swing;
            }
            double slide = -moving.dot(across) * share * 0.35 / dt;
            double total = Math.hypot(wanted, slide);
            double keep = total > hold ? hold / total : 1;
            pushFor(along.scale(wanted * keep).add(across.scale(slide * keep)), high, dt);
        }
    }

    /** How hard the two tracks push against each other to turn it, or to keep it from turning. */
    private double swing(TrackSpec tracks, DriverInput input, double speed, Vec3 up) {
        if (bare != 0) {
            return 0; // with one track gone, the other can only drag it round
        }
        // Backing up, it follows the wheel as a car would
        double way = speed < -1 || (input.throttle() < 0 && speed < 0.5) ? -1 : 1;
        double wanted = power > 0 ? way * steer * tracks.spin() / (1 + Math.abs(speed) / tracks.steady()) : 0;
        return (wanted - spin.dot(up)) * inertia.y() / (SWING_SECONDS * tracks.apart());
    }

    /** The engine's push. In low gear it also makes up for the hill, so a loaded truck can climb block steps. */
    private double drive(DriverInput input, Vec3 along, double speed, double mass) {
        VehicleSpec.Engine e = spec.engine();
        double throttle = Vec3.clamp(input.throttle(), -1, 1);
        if (throttle == 0 || input.handbrake() || throttle * speed < -0.5) {
            return 0;
        }
        double limit = throttle > 0 ? e.topSpeed() : e.reverse();
        double fade = Math.min(1, e.power() / Math.max(Math.abs(speed), 0.1));
        double push = e.pull() * fade * Math.max(0, 1 - Math.pow(Math.abs(speed) / limit, 4));
        double hill = Math.max(0, Math.max(along.y(), rotation.rotate(new Vec3(0, 0, 1)).y()) * Math.signum(throttle)) * GRAVITY * 1.1 * Math.min(1, fade * 1.2);
        double steepness = rotation.rotate(new Vec3(0, 0, 1)).y() * Math.signum(throttle);
        double pull = Vec3.clamp((TOO_STEEP - steepness) / (TOO_STEEP - STEEP), 0, 1);
        return power * mass * pull * (throttle * push + Math.signum(throttle) * hill);
    }

    private double braking(DriverInput input, double speed) {
        double most = spec.engine().brakes();
        if (input.handbrake()) {
            return most * 1.4;
        }
        if (input.throttle() * speed < -0.5) {
            return most * Math.abs(input.throttle());
        }
        // Off the pedals it rolls gently to a stop, and then holds.
        return input.throttle() != 0 ? 0.1 : Math.abs(speed) < 0.6 ? most : 1.4;
    }

    /** Moves on without a ground, for a copy of another vehicle. */
    private void drift(double dt) {
        double speed = velocity.horizontalLength();
        double pushed = velocity.sub(state.velocity()).horizontalLength();
        if (pushed > 0.1 && speed > 1e-6) {
            double keep = Math.max(0, 1 - DRAGGED * dt / speed);
            velocity = new Vec3(velocity.x() * keep, velocity.y(), velocity.z() * keep);
        }
        centre = centre.add(velocity.scale(dt));
        rotation = rotation.spun(spin, dt);
    }

    /** How fast it is moving now, which for a copy given to {@link #tick} includes the pushes it got. */
    public Vec3 velocity() {
        return velocity;
    }

    private Vec3 origin() {
        return centre.sub(rotation.rotate(spec.balance()));
    }

    /** Keeps the bodywork of two vehicles apart, and shares the blow between them by their weight. */
    private void bump(VehicleBody other) {
        Box here = worldBounds(rotation, origin(), spec.bounds()).grow(SKIN);
        if (!here.overlaps(worldBounds(other.rotation, other.origin(), other.spec.bounds()))) {
            return;
        }
        collide(other, this);
        other.collide(this, this);
    }

    /** Pushes the corners and edges of this hull that are inside the other one back out. */
    private void collide(VehicleBody other, VehicleBody struck) {
        Quat into = other.rotation.inverse();
        Vec3 from = other.origin();
        // Side by side, two bonnets are level, and the shortest way out would be over the top
        boolean stacked = Math.abs(into.rotate(centre.sub(other.centre)).y()) > STACKED;
        for (Vec3 local : hullPoints) {
            Vec3 at = centre.add(rotation.rotate(local.sub(spec.balance())));
            Vec3 inside = into.rotate(at.sub(from));
            for (Box box : other.spec.hull()) {
                Box touching = box.grow(SKIN);
                if (!touching.contains(inside)) {
                    continue;
                }
                Vec3 out = wayOut(inside, touching, other.spec.hull(), stacked);
                if (out.lengthSq() > 0) {
                    double depth = out.length();
                    push(other, at, other.rotation.rotate(out.scale(1 / depth)), depth - SKIN, struck);
                }
                break;
            }
        }
    }

    /** The shortest way out of one box of a hull that does not lead into another. */
    private static Vec3 wayOut(Vec3 at, Box box, List<Box> hull, boolean upOrDown) {
        Vec3[] ways = {new Vec3(0, box.maxY() - at.y(), 0), new Vec3(box.minX() - at.x(), 0, 0),
                new Vec3(box.maxX() - at.x(), 0, 0), new Vec3(0, 0, box.minZ() - at.z()),
                new Vec3(0, 0, box.maxZ() - at.z()), new Vec3(0, box.minY() - at.y(), 0)};
        Vec3 best = Vec3.ZERO;
        for (Vec3 way : ways) {
            if (way.y() != 0 && !upOrDown) {
                continue;
            }
            if ((best.lengthSq() == 0 || way.lengthSq() < best.lengthSq()) && isClear(at.add(way), hull)) {
                best = way;
            }
        }
        return best;
    }

    private void push(VehicleBody other, Vec3 at, Vec3 normal, double depth, VehicleBody struck) {
        Vec3 arm = at.sub(centre);
        Vec3 otherArm = at.sub(other.centre);
        double into = other.velocityAt(at).sub(velocityAt(at)).dot(normal);
        double part = Vec3.clamp(depth * 8, 0, 1.8);
        if (into + part <= 0) {
            return;
        }
        double yields = yieldAlong(arm, normal) + other.yieldAlong(otherArm, normal);
        double impulse = (into + part) / yields;
        struck.knock = Math.max(struck.knock, into);
        applyImpulse(normal.scale(impulse), arm);
        other.applyImpulse(normal.scale(-impulse), otherArm);
        Vec3 along = velocityAt(at).sub(other.velocityAt(at));
        along = along.sub(normal.scale(along.dot(normal)));
        double sliding = along.length();
        if (sliding > 1e-3) {
            Vec3 rub = along.scale(-Math.min(impulse * 0.35, sliding / yields * 0.5) / sliding);
            applyImpulse(rub, arm);
            other.applyImpulse(rub.scale(-1), otherArm);
        }
    }

    /** How easily a point moves when pushed: a corner gives more than the middle. */
    private double yieldAlong(Vec3 arm, Vec3 normal) {
        return 1 / spec.mass() + turnFrom(arm.cross(normal)).cross(arm).dot(normal);
    }

    /** Keeps the bodywork out of the blocks. */
    private void bump(Ground ground) {
        if (righting > 0) {
            return;
        }
        if (indexed == null || indexed.boxes() != ground.boxes()) {
            indexed = ground;
            index = new BoxIndex(ground.boxes());
        }
        Box hull = worldBounds(rotation, centre.sub(rotation.rotate(spec.balance())), spec.bounds());
        if (index.isEmpty() || ground.boxes().stream().noneMatch(hull::overlaps)) {
            return;
        }
        for (Vec3 local : hullPoints) {
            Vec3 at = centre.add(rotation.rotate(local.sub(spec.balance())));
            Box box = index.at(at, hull);
            if (box != null) {
                pushOut(at, box, hull);
            }
        }
    }

    private void pushOut(Vec3 at, Box box, Box hull) {
        double up = box.maxY() - at.y();
        double[] depth = {up, at.x() - box.minX(), box.maxX() - at.x(), at.z() - box.minZ(), box.maxZ() - at.z(),
                at.y() - box.minY()};
        Vec3[] ways = {Vec3.UP, new Vec3(-1, 0, 0), new Vec3(1, 0, 0), new Vec3(0, 0, -1), new Vec3(0, 0, 1),
                new Vec3(0, -1, 0)};
        int best = -1;
        for (int i = 0; i < ways.length; i++) {
            if ((best < 0 || depth[i] < depth[best]) && index.at(at.add(ways[i].scale(depth[i] + 0.02)), hull) == null) {
                best = i;
                if (i == 0 && up < 0.5) {
                    break; // it can slide over a low edge instead of stopping dead
                }
            }
        }
        if (best < 0) {
            return;
        }
        Vec3 normal = ways[best];
        Vec3 arm = at.sub(centre);
        Vec3 moving = velocityAt(at);
        double into = -moving.dot(normal);
        double part = Math.min(depth[best] * 8, 1.8);
        if (into + part <= 0) {
            return;
        }
        double yields = yieldAlong(arm, normal);
        double impulse = (into + part) / yields;
        if (best != 0) {
            knock = Math.max(knock, into);
        }
        applyImpulse(normal.scale(impulse), arm);
        Vec3 along = velocityAt(at);
        along = along.sub(normal.scale(along.dot(normal)));
        double sliding = along.length();
        if (sliding > 1e-3) {
            applyImpulse(along.scale(-Math.min(impulse * 0.35, sliding / yields * 0.5) / sliding), arm);
        }
    }

    /**
     * What the hull of an aircraft runs into on its way through a tick, or null. A nose that digs in turns the whole
     * plane about itself, so its speed goes little by little and no single tick tells how hard it came down.
     *
     * @param from how it was flying when the tick began
     */
    public Impact.Strike meets(VehicleState from, Ground ground) {
        BoxIndex blocks = new BoxIndex(ground.boxes());
        double dt = 0.05 / STEPS;
        Box reach = worldBounds(from.rotation(), from.position(), spec.bounds()).grow(1 + (from.velocity().length() + from.spin().length() * spec.bounds().maxZ()) * 0.06);
        if (blocks.isEmpty() || ground.boxes().stream().noneMatch(reach::overlaps)) {
            return null;
        }
        // The nose swings down by itself as well, often faster than the plane sinks
        Vec3 middle = from.toWorld(spec.balance());
        List<Vec3> starts = new ArrayList<>(hullPoints.size());
        List<Vec3> ways = new ArrayList<>(hullPoints.size());
        for (Vec3 local : hullPoints) {
            Vec3 at = from.toWorld(local);
            starts.add(at);
            ways.add(from.velocity().add(from.spin().cross(at.sub(middle))));
        }
        for (int i = 0; i <= STEPS + 2; i++) {
            Impact.Strike worst = null;
            for (int p = 0; p < starts.size(); p++) {
                Vec3 way = ways.get(p);
                Vec3 at = starts.get(p).add(way.scale(dt * i));
                Box box = blocks.at(at, reach);
                if (box == null) {
                    continue;
                }
                boolean body = Math.abs(hullPoints.get(p).x()) < MIDDLE;
                Vec3 normal = side(at, box, way, body);
                double whole = normal == null ? 0 : -from.velocity().dot(normal);
                if (whole <= 0) {
                    continue;
                }
                double speed = body ? Math.max(whole, -way.dot(normal)) : whole;
                if (speed > (worst == null ? 0 : worst.speed()) && blocks.at(at.add(normal), reach) == null) {
                    worst = new Impact.Strike(at, normal, speed, whole);
                }
            }
            if (worst != null) {
                return worst;
            }
        }
        return null;
    }

    /** The side of a block that a point came in by. A step it could slide over is none, nor is what a wing tip clips. */
    private static Vec3 side(Vec3 at, Box box, Vec3 moving, boolean middle) {
        double deep = box.maxY() - at.y();
        if (deep < Math.max(0.35, -moving.y() * 0.05 / STEPS * 1.5)) {
            return Vec3.UP;
        }
        if (!middle) {
            return null;
        }
        return Math.abs(moving.x()) > Math.abs(moving.z()) ? new Vec3(-Math.signum(moving.x()), 0, 0)
                : new Vec3(0, 0, -Math.signum(moving.z()));
    }

    private static boolean isClear(Vec3 at, List<Box> boxes) {
        for (Box box : boxes) {
            if (box.contains(at)) {
                return false;
            }
        }
        return true;
    }

    /** Where it is at this moment, in the middle of a tick. */
    VehicleState now() {
        return capture(0);
    }

    /** Speeds up all of it alike, by so many blocks per second squared. */
    void pushAll(Vec3 faster, double dt) {
        velocity = velocity.add(faster.scale(dt));
    }

    void turnAll(Vec3 faster, double dt) {
        spin = spin.add(faster.scale(dt));
    }

    Vec3 velocityAt(Vec3 at) {
        return velocity.add(spin.cross(at.sub(centre)));
    }

    void pushFor(Vec3 force, Vec3 at, double dt) {
        applyImpulse(force.scale(dt), at.sub(centre));
    }

    private void applyImpulse(Vec3 impulse, Vec3 arm) {
        velocity = velocity.add(impulse.scale(1 / spec.mass()));
        spin = spin.add(turnFrom(arm.cross(impulse)));
    }

    /** The change of spin a turning impulse gives, which depends on which way the vehicle lies. */
    private Vec3 turnFrom(Vec3 twist) {
        Vec3 local = rotation.inverse().rotate(twist);
        return rotation.rotate(new Vec3(local.x() / inertia.x(), local.y() / inertia.y(), local.z() / inertia.z()));
    }

    /**
     * How far each wheel is pressed in when it rests on the ground as drawn. The body starts to rise before a
     * ledge, and this lets the wheels hang down to meet the ground meanwhile.
     */
    public static void restWheels(VehicleSpec spec, VehicleState state, Ground ground, int flatWheels,
                                  double[] pressed) {
        Vec3 up = state.up();
        for (int i = 0; i < pressed.length; i++) {
            WheelSpec wheel = spec.wheels().get(i);
            Vec3 hub = state.toWorld(wheel.hub());
            double r = radius(spec, i, flatWheels);
            double need = Double.NEGATIVE_INFINITY;
            for (int b = 0; b < ground.boxes().size(); b++) {
                Box box = ground.boxes().get(b);
                if (!ground.open()[b] || box.maxY() > hub.y() + spec.suspension().travel() + r) {
                    continue;
                }
                double dx = Math.max(0, Math.max(box.minX() - hub.x(), hub.x() - box.maxX()));
                double dz = Math.max(0, Math.max(box.minZ() - hub.z(), hub.z() - box.maxZ()));
                double off = dx * dx + dz * dz;
                if (off < r * r) {
                    need = Math.max(need, box.maxY() + Math.sqrt(r * r - off));
                }
            }
            pressed[i] = Vec3.clamp((need - hub.y()) / Math.max(0.4, up.y()), 0, spec.suspension().travel());
        }
    }

    /** The upright box around a turned one. */
    public static Box worldBounds(Quat rotation, Vec3 origin, Box box) {
        double x = (box.maxX() - box.minX()) / 2;
        double y = (box.maxY() - box.minY()) / 2;
        double z = (box.maxZ() - box.minZ()) / 2;
        Vec3 mid = origin.add(rotation.rotate(new Vec3(box.minX() + x, box.minY() + y, box.minZ() + z)));
        Vec3 a = rotation.rotate(new Vec3(x, 0, 0));
        Vec3 b = rotation.rotate(new Vec3(0, y, 0));
        Vec3 c = rotation.rotate(new Vec3(0, 0, z));
        double rx = Math.abs(a.x()) + Math.abs(b.x()) + Math.abs(c.x());
        double ry = Math.abs(a.y()) + Math.abs(b.y()) + Math.abs(c.y());
        double rz = Math.abs(a.z()) + Math.abs(b.z()) + Math.abs(c.z());
        return new Box(mid.x() - rx, mid.y() - ry, mid.z() - rz, mid.x() + rx, mid.y() + ry, mid.z() + rz);
    }

    /** Points over the skin of the hull, close enough together that no block fits between them. */
    private static List<Vec3> surfacePoints(List<Box> hull) {
        List<Vec3> points = new ArrayList<>();
        for (Box b : hull) {
            int nx = cells(b.maxX() - b.minX());
            int ny = cells(b.maxY() - b.minY());
            int nz = cells(b.maxZ() - b.minZ());
            for (int i = 0; i <= nx; i++) {
                for (int j = 0; j <= ny; j++) {
                    for (int k = 0; k <= nz; k++) {
                        if (i == 0 || i == nx || j == 0 || j == ny || k == 0 || k == nz) {
                            points.add(new Vec3(b.minX() + (b.maxX() - b.minX()) * i / nx,
                                    b.minY() + (b.maxY() - b.minY()) * j / ny,
                                    b.minZ() + (b.maxZ() - b.minZ()) * k / nz));
                        }
                    }
                }
            }
        }
        return List.copyOf(points);
    }

    private static int cells(double length) {
        return Math.max(1, (int) Math.ceil(length / 0.8));
    }
}
