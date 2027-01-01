package com.conasg.modernwarfare.core.ragdoll;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.Box;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.vehicle.WheelSpec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * A body that falls: six boxes with weight, held together at neck, shoulders and hips, which bend only as far as those do. Each
 * box touches the world with a few balls inside it, so it rolls over edges instead of catching on them.
 *
 * <p>Somebody alive is no sack. They throw their arms about in the air, put them out toward the ground they are about to hit,
 * tuck in their head, and go loose once they slide. Somebody dead does none of that.
 *
 * <p>Joints and contacts are put right by moving the boxes, and how fast each goes follows from where it ended up. Many small
 * steps with one correction each are steadier than few steps with many.
 */
public final class Ragdoll {

    public static final double TICK = 0.05;
    /** More than the vehicles have: at their true weight, things as small as people look as if they fell in slow motion. */
    public static final double GRAVITY = 15;
    private static final int STEPS = 14;
    private static final double DT = TICK / STEPS;
    private static final double BALL = 2 * BodyPart.DOT;
    private static final double GRIP = 0.62;
    private static final double VEHICLE_GRIP = 0.35;
    /** Where the balls sit that keep limbs out of each other. */
    private static final double APART = 3.5 * BodyPart.DOT;
    private static final double FASTEST = 45;
    private static final double FASTEST_SPIN = 28;
    /** Sliding slower than this counts as lying still. */
    private static final double STILL = 0.22;
    private static final double STILL_SPIN = 0.7;
    private static final Vec3 DOWN = new Vec3(0, -1, 0);
    private static final BodyPart[] PARTS = BodyPart.values();
    private static final int TORSO = 0;
    private static final int HEAD = 1;

    /** A box with weight. */
    private static final class Lump {
        private final BodyPart part;
        private final double light;
        private final Vec3 nimble;
        private final List<Vec3> balls;
        private Vec3 at;
        private Quat turn;
        private Vec3 v = Vec3.ZERO;
        private Vec3 w = Vec3.ZERO;
        private Vec3 wasAt;
        private Quat wasTurned;

        private Lump(BodyPart part, Vec3 at, Quat turn) {
            this.part = part;
            this.at = at;
            this.turn = turn;
            this.wasAt = at;
            this.wasTurned = turn;
            this.light = 1 / part.mass();
            Vec3 h = part.half();
            double third = part.mass() / 3;
            this.nimble = new Vec3(1 / (third * (h.y() * h.y() + h.z() * h.z())), 1 / (third * (h.x() * h.x() + h.z() * h.z())) * 0.6,
                    1 / (third * (h.x() * h.x() + h.y() * h.y())));
            this.balls = balls(h);
        }

        private static List<Vec3> balls(Vec3 half) {
            List<Vec3> all = new ArrayList<>();
            int nx = half.x() > BALL * 1.5 ? 2 : 1;
            int ny = half.y() > BALL * 2.5 ? 3 : 2;
            int nz = half.z() > BALL * 1.5 ? 2 : 1;
            for (int x = 0; x < nx; x++) {
                for (int y = 0; y < ny; y++) {
                    for (int z = 0; z < nz; z++) {
                        all.add(new Vec3(spot(x, nx, half.x()), spot(y, ny, half.y()), spot(z, nz, half.z())));
                    }
                }
            }
            return all;
        }

        private static double spot(int i, int n, double half) {
            return n == 1 ? 0 : (half - BALL) * (2.0 * i / (n - 1) - 1);
        }

        /** How it turns for a push that would turn it: the world's axes in, the world's axes out. */
        private Vec3 yields(Vec3 push) {
            Vec3 own = turn.inverse().rotate(push);
            return turn.rotate(new Vec3(own.x() * nimble.x(), own.y() * nimble.y(), own.z() * nimble.z()));
        }

        /** How easily a place on it moves one way. */
        private double give(Vec3 arm, Vec3 way) {
            Vec3 twist = arm.cross(way);
            return light + twist.dot(yields(twist));
        }

        private void shift(Vec3 arm, Vec3 push) {
            at = at.add(push.scale(light));
            rotate(yields(arm.cross(push)));
        }

        private void rotate(Vec3 by) {
            double angle = by.length();
            if (angle > 1e-12) {
                turn = Quat.aroundAxis(by.scale(1 / angle), Math.min(angle, 0.5)).times(turn).normalize();
            }
        }

        private void kick(Vec3 arm, Vec3 push) {
            v = v.add(push.scale(light));
            w = w.add(yields(arm.cross(push)));
        }

        private Vec3 speedAt(Vec3 arm) {
            return v.add(w.cross(arm));
        }

        /** How fast a place on it has been moving in this step so far. */
        private Vec3 moved(Vec3 arm) {
            Vec3 own = turn.inverse().rotate(arm);
            return at.add(arm).sub(wasAt).sub(wasTurned.rotate(own));
        }
    }

    /** Something a part of the body leans on in this step. */
    private record Touch(Lump lump, Vec3 arm, Vec3 out, Vec3 surface, double before, boolean vehicle) {
    }

    private final Lump[] lumps = new Lump[PARTS.length];
    private final List<Touch> touches = new ArrayList<>();
    private final Quat[] wanted = new Quat[PARTS.length];
    private final double[] strength = new double[PARTS.length];
    private final Random chance;
    private final double[] habits = new double[6];
    private boolean alive;
    private double age;
    private double dead;
    private double calm;
    private double aloft;
    private boolean wet;
    private double blow;
    private double slap;
    private double runOver;
    /** How far the legs have given way: they slide up into the hips, which is what knees that buckle look like here. */
    private double buckled;

    public Ragdoll(BodyPose pose, boolean alive, long seed) {
        this.alive = alive;
        this.chance = new Random(seed);
        for (int i = 0; i < lumps.length; i++) {
            lumps[i] = new Lump(PARTS[i], pose.at().get(i), pose.turn().get(i));
        }
        for (int i = 0; i < habits.length; i++) {
            habits[i] = chance.nextDouble() * 2 - 1;
        }
        Arrays.fill(wanted, Quat.IDENTITY);
    }

    public BodyPose pose() {
        return new BodyPose(Arrays.stream(lumps).map(l -> l.at).toList(), Arrays.stream(lumps).map(l -> l.turn).toList());
    }

    /** The whole of them goes along with this. */
    public void carry(Vec3 velocity) {
        for (Lump l : lumps) {
            l.v = l.v.add(velocity);
        }
    }

    /**
     * A blast or something big throws them. It catches some parts more than others, so they tumble.
     *
     * @param low from 0 for a push in the middle to 1 for one that takes their feet away, and -1 for one at the head
     */
    public void hurl(Vec3 velocity, double low) {
        Vec3 middle = middle();
        for (Lump l : lumps) {
            Vec3 off = l.at.sub(middle);
            double share = 1 - low * 0.75 * Vec3.clamp(off.y() / 0.8, -1, 1) + (chance.nextDouble() - 0.5) * 0.35;
            l.v = l.v.add(velocity.scale(share));
        }
        double strong = Math.min(velocity.length(), 14);
        Vec3 spin = new Vec3(chance.nextGaussian(), chance.nextGaussian() * 0.8, chance.nextGaussian()).scale(strong * 0.13);
        for (Lump l : lumps) {
            l.w = l.w.add(spin);
            l.v = l.v.add(spin.cross(l.at.sub(middle)));
        }
        calm = 0;
    }

    /**
     * Something small strikes one place.
     *
     * @param push in kilograms times blocks per second
     */
    public void strike(Vec3 where, Vec3 push) {
        Lump nearest = lumps[TORSO];
        double best = Double.POSITIVE_INFINITY;
        for (Lump l : lumps) {
            Vec3 h = l.part.half();
            double away = new Box(-h.x(), -h.y(), -h.z(), h.x(), h.y(), h.z()).distance(l.turn.inverse().rotate(where.sub(l.at)));
            if (away < best) {
                best = away;
                nearest = l;
            }
        }
        nearest.kick(where.sub(nearest.at), push);
        calm = 0;
    }

    /** They go limp. */
    public void die() {
        if (alive) {
            alive = false;
            dead = 0;
        }
    }

    public boolean isAlive() {
        return alive;
    }

    public Vec3 middle() {
        Vec3 sum = Vec3.ZERO;
        double mass = 0;
        for (Lump l : lumps) {
            sum = sum.add(l.at.scale(l.part.mass()));
            mass += l.part.mass();
        }
        return sum.scale(1 / mass);
    }

    public Vec3 velocity() {
        Vec3 sum = Vec3.ZERO;
        double mass = 0;
        for (Lump l : lumps) {
            sum = sum.add(l.v.scale(l.part.mass()));
            mass += l.part.mass();
        }
        return sum.scale(1 / mass);
    }

    /** Seconds they have lain still. */
    public double calm() {
        return calm;
    }

    public boolean isInWater() {
        return wet;
    }

    /** How fast head or torso hit something in the last tick, in blocks per second. */
    public double blow() {
        return blow;
    }

    /** The same for any part, which is what is heard. */
    public double slap() {
        return slap;
    }

    /** How fast a vehicle hit them or rolled onto them in the last tick. */
    public double runOver() {
        return runOver;
    }

    public void tick(Obstacles around) {
        blow = 0;
        slap = 0;
        runOver = 0;
        act(around);
        List<List<Box>> near = new ArrayList<>();
        for (Lump l : lumps) {
            double reach = 0.5 + l.v.length() * TICK * 1.5;
            near.add(around.blocks().stream().filter(b -> b.distance(l.at) < reach).toList());
        }
        boolean touched = false;
        for (int i = 0; i < STEPS; i++) {
            step(around, near, i * DT);
            touched |= !touches.isEmpty();
        }
        age += TICK;
        dead = alive ? 0 : dead + TICK;
        aloft = touched ? 0 : aloft + TICK;
        double fastest = 0;
        double turns = 0;
        for (Lump l : lumps) {
            fastest = Math.max(fastest, l.v.length());
            turns = Math.max(turns, l.w.length());
        }
        boolean still = touched && lumps[TORSO].v.length() < STILL && lumps[TORSO].w.length() < STILL_SPIN && fastest < STILL * 4 && turns < STILL_SPIN * 5;
        calm = still ? calm + TICK : 0;
        wet = around.water() > lumps[TORSO].at.y();
    }

    private void step(Obstacles around, List<List<Box>> near, double time) {
        for (Lump l : lumps) {
            l.wasAt = l.at;
            l.wasTurned = l.turn;
            l.v = l.v.add(0, -GRAVITY * DT, 0);
            buoy(l, around.water());
            l.at = l.at.add(l.v.scale(DT));
            l.turn = l.turn.spun(l.w, DT);
        }
        touches.clear();
        for (int i = 1; i < lumps.length; i++) {
            bend(lumps[i]);
        }
        keepApart();
        for (int i = 1; i < lumps.length; i++) {
            join(lumps[i]);
        }
        for (Obstacles.Mover mover : around.movers()) {
            meet(mover, time);
        }
        for (int i = 0; i < lumps.length; i++) {
            for (Box b : near.get(i)) {
                land(lumps[i], b, near.get(i));
            }
        }
        for (Lump l : lumps) {
            l.v = capped(l.at.sub(l.wasAt).scale(1 / DT), FASTEST);
            Quat d = l.turn.times(l.wasTurned.inverse());
            l.w = capped(new Vec3(d.x(), d.y(), d.z()).scale((d.w() < 0 ? -2 : 2) / DT), FASTEST_SPIN);
        }
        for (Touch t : touches) {
            settle(t);
        }
        for (int i = 1; i < lumps.length; i++) {
            pull(lumps[i]);
        }
        for (Lump l : lumps) {
            l.v = l.v.scale(1 - 0.04 * DT);
            l.w = l.w.scale(1 - 0.5 * DT);
        }
    }

    private static Vec3 capped(Vec3 v, double most) {
        double size = v.length();
        return size > most ? v.scale(most / size) : v;
    }

    /** Water carries them, and slows them down. */
    private static void buoy(Lump l, double water) {
        double deep = Vec3.clamp((water - l.at.y()) / (2 * BALL) + 0.5, 0, 1);
        if (deep > 0) {
            double lift = l.part.isLeg() ? 0.97 : 1.12;
            l.v = l.v.add(0, GRAVITY * lift * deep * DT, 0).scale(1 - 2.4 * deep * DT);
            l.w = l.w.scale(1 - 2.8 * deep * DT);
        }
    }

    // --- Joints --------------------------------------------------------------------------------

    private Vec3 joint(Lump l) {
        return l.part.isLeg() ? l.part.joint().add(0, -buckled, 0) : l.part.joint();
    }

    private void join(Lump l) {
        Lump torso = lumps[TORSO];
        Vec3 a = torso.turn.rotate(l.part.socket());
        Vec3 b = l.turn.rotate(joint(l));
        Vec3 gap = torso.at.add(a).sub(l.at).sub(b);
        double size = gap.length();
        if (size > 1e-9) {
            Vec3 way = gap.scale(1 / size);
            Vec3 push = way.scale(size / (torso.give(a, way) + l.give(b, way)));
            l.shift(b, push);
            torso.shift(a, push.scale(-1));
        }
    }

    /** Keeps a joint within what it can do: how far it swings out, and how far it turns about the limb itself. */
    private void bend(Lump l) {
        Lump torso = lumps[TORSO];
        Quat own = torso.turn.inverse().times(l.turn);
        Vec3 points = own.rotate(l.part == BodyPart.HEAD ? Vec3.UP : DOWN);
        Vec3 middle = rests(l.part);
        double off = Math.acos(Vec3.clamp(points.dot(middle), -1, 1)) - swings(l.part);
        if (off > 0) {
            turnTogether(l, torso.turn.rotate(points.cross(middle).normalize()), off);
        }
        if (own.y() * own.y() + own.w() * own.w() > 0.06) {
            double twist = 2 * Math.atan2(own.y(), own.w());
            twist = twist > Math.PI ? twist - 2 * Math.PI : twist < -Math.PI ? twist + 2 * Math.PI : twist;
            double most = l.part.isLeg() ? 0.45 : l.part.isArm() ? 1.3 : 1.1;
            if (Math.abs(twist) > most) {
                turnTogether(l, l.turn.rotate(Vec3.UP), (most - Math.abs(twist)) * Math.signum(twist));
            }
        }
    }

    private void turnTogether(Lump l, Vec3 axis, double angle) {
        Lump torso = lumps[TORSO];
        Vec3 mine = l.yields(axis);
        Vec3 other = torso.yields(axis);
        double push = angle / (axis.dot(mine) + axis.dot(other));
        l.rotate(mine.scale(push));
        torso.rotate(other.scale(-push));
    }

    /** The middle of everywhere a limb can point, as seen from the torso. */
    private static Vec3 rests(BodyPart part) {
        return switch (part) {
            case RIGHT_ARM, LEFT_ARM -> new Vec3(part.side() * 0.55, -0.25, 0.8).normalize();
            case RIGHT_LEG, LEFT_LEG -> new Vec3(part.side() * 0.2, -0.85, 0.5).normalize();
            case HEAD, TORSO -> new Vec3(0, 1, 0.15).normalize();
        };
    }

    private static double swings(BodyPart part) {
        return part.isArm() ? 1.75 : part.isLeg() ? 1.2 : 0.8;
    }

    /** Arms do not go through the chest, nor legs through each other. */
    private void keepApart() {
        for (int i = 2; i < lumps.length; i++) {
            Lump l = lumps[i];
            for (Vec3 ball : l.balls) {
                if (ball.y() > BALL) {
                    continue; // what is next to the joint always touches
                }
                if (l.part.isArm()) {
                    keepOut(l, ball, lumps[TORSO]);
                    keepOut(l, ball, lumps[HEAD]);
                }
                for (int j = i + 1; j < lumps.length; j++) {
                    for (Vec3 theirs : lumps[j].balls) {
                        if (theirs.y() <= BALL) {
                            keepOff(l, ball, lumps[j], theirs);
                        }
                    }
                }
            }
        }
    }

    private static void keepOff(Lump l, Vec3 ball, Lump o, Vec3 theirs) {
        Vec3 a = l.turn.rotate(ball);
        Vec3 b = o.turn.rotate(theirs);
        Vec3 gap = l.at.add(a).sub(o.at).sub(b);
        double size = gap.length();
        if (size < APART && size > 1e-6) {
            part(l, a, o, b, gap.scale(1 / size), APART - size);
        }
    }

    private static void keepOut(Lump l, Vec3 ball, Lump box) {
        Vec3 a = l.turn.rotate(ball);
        Vec3 p = box.turn.inverse().rotate(l.at.add(a).sub(box.at));
        Vec3 h = box.part.half();
        Vec3 near = new Vec3(Vec3.clamp(p.x(), -h.x(), h.x()), Vec3.clamp(p.y(), -h.y(), h.y()), Vec3.clamp(p.z(), -h.z(), h.z()));
        Vec3 out = p.sub(near);
        double size = out.length();
        double deep = BALL * 0.8 - size;
        if (deep <= 0) {
            return;
        }
        if (size < 1e-6) {
            out = new Box(-h.x(), -h.y(), -h.z(), h.x(), h.y(), h.z()).sideAt(p);
            deep = 0.03;
        } else {
            out = out.scale(1 / size);
        }
        part(l, a, box, box.turn.rotate(near), box.turn.rotate(out), deep);
    }

    private static void part(Lump l, Vec3 a, Lump o, Vec3 b, Vec3 way, double deep) {
        Vec3 push = way.scale(Math.min(deep, 0.03) / (l.give(a, way) + o.give(b, way)));
        l.shift(a, push);
        o.shift(b, push.scale(-1));
    }

    // --- The world -----------------------------------------------------------------------------

    private void land(Lump l, Box b, List<Box> near) {
        for (Vec3 ball : l.balls) {
            Vec3 arm = l.turn.rotate(ball);
            Vec3 c = l.at.add(arm);
            double x = c.x() - Vec3.clamp(c.x(), b.minX(), b.maxX());
            double y = c.y() - Vec3.clamp(c.y(), b.minY(), b.maxY());
            double z = c.z() - Vec3.clamp(c.z(), b.minZ(), b.maxZ());
            double size = x * x + y * y + z * z;
            if (size >= BALL * BALL) {
                continue;
            }
            if (size > 1e-12) {
                size = Math.sqrt(size);
                lean(l, arm, new Vec3(x / size, y / size, z / size), BALL - size, Vec3.ZERO, false);
            } else {
                inside(l, arm, c, b, near);
            }
        }
    }

    /** The middle of a ball is in a block already, so it goes back out the nearest way that is free. */
    private void inside(Lump l, Vec3 arm, Vec3 c, Box b, List<Box> near) {
        double[] deep = {c.x() - b.minX(), b.maxX() - c.x(), c.y() - b.minY(), b.maxY() - c.y(), c.z() - b.minZ(), b.maxZ() - c.z()};
        Vec3 out = null;
        double least = Double.POSITIVE_INFINITY;
        for (int i = 0; i < deep.length; i++) {
            double way = i % 2 == 0 ? -1 : 1;
            Vec3 side = new Vec3(i < 2 ? way : 0, i / 2 == 1 ? way : 0, i > 3 ? way : 0);
            Vec3 beyond = c.add(side.scale(deep[i] + 0.02));
            if (deep[i] < least && near.stream().noneMatch(o -> o != b && o.contains(beyond))) {
                least = deep[i];
                out = side;
            }
        }
        if (out != null) {
            lean(l, arm, out, least + BALL, Vec3.ZERO, false);
        }
    }

    private void meet(Obstacles.Mover mover, double time) {
        VehicleState s = mover.after(time);
        double half = mover.spec().wheels().isEmpty() ? 0 : 0.2;
        for (Lump l : lumps) {
            for (Vec3 ball : l.balls) {
                Vec3 arm = l.turn.rotate(ball);
                Vec3 p = s.toLocal(l.at.add(arm));
                for (Box b : mover.spec().hull()) {
                    double away = b.distance(p);
                    if (away < BALL) {
                        Vec3 near = new Vec3(Vec3.clamp(p.x(), b.minX(), b.maxX()), Vec3.clamp(p.y(), b.minY(), b.maxY()), Vec3.clamp(p.z(), b.minZ(), b.maxZ()));
                        Vec3 out = away > 1e-6 ? p.sub(near).scale(1 / away) : b.sideAt(p);
                        bump(l, arm, s, out, BALL - away, null);
                    }
                }
                for (WheelSpec wheel : mover.spec().wheels()) {
                    Vec3 off = p.sub(wheel.hub());
                    double high = Math.hypot(off.y(), off.z());
                    double deep = wheel.radius() + BALL - high;
                    double beside = half + BALL - Math.abs(off.x());
                    if (deep > 0 && beside > 0 && high > 1e-6) {
                        Vec3 out = beside < deep ? new Vec3(Math.signum(off.x()), 0, 0) : new Vec3(0, off.y() / high, off.z() / high);
                        bump(l, arm, s, out, Math.min(deep, beside), wheel);
                    }
                }
            }
        }
    }

    private void bump(Lump l, Vec3 arm, VehicleState s, Vec3 out, double deep, WheelSpec wheel) {
        Vec3 way = s.rotation().rotate(out);
        Vec3 surface = Obstacles.Mover.surface(s, l.at.add(arm), wheel);
        runOver = Math.max(runOver, surface.sub(l.speedAt(arm)).dot(way));
        lean(l, arm, way, deep, surface, true);
    }

    /** A ball is some way into something, comes out of it again and rubs against it. */
    private void lean(Lump l, Vec3 middle, Vec3 out, double deep, Vec3 surface, boolean vehicle) {
        Vec3 arm = middle.sub(out.scale(BALL));
        double before = l.speedAt(arm).sub(surface).dot(out);
        if (!vehicle) {
            slap = Math.max(slap, -before);
            if (l.part == BodyPart.TORSO || l.part == BodyPart.HEAD) {
                blow = Math.max(blow, -before);
            }
        }
        double push = Math.min(deep, 0.06) / l.give(arm, out);
        l.shift(arm, out.scale(push));
        Vec3 slid = l.moved(arm).sub(surface.scale(DT));
        slid = slid.sub(out.scale(slid.dot(out)));
        double far = slid.length();
        if (far > 1e-9) {
            Vec3 along = slid.scale(-1 / far);
            l.shift(arm, along.scale(Math.min(far / l.give(arm, along), push * (vehicle ? VEHICLE_GRIP : GRIP))));
        }
        touches.add(new Touch(l, arm, out, surface, before, vehicle));
    }

    /** Being moved out of something must not throw them back. They hardly bounce. */
    private void settle(Touch t) {
        double away = t.lump.speedAt(t.arm).sub(t.surface).dot(t.out);
        double wantedAway = t.before < -2 ? -t.before * (t.vehicle ? 0.25 : 0.1) : 0;
        if (away > wantedAway && t.before < 0) {
            t.lump.kick(t.arm, t.out.scale((wantedAway - away) / t.lump.give(t.arm, t.out)));
        }
    }

    // --- Muscles -------------------------------------------------------------------------------

    /** Turns a limb toward where they want it, as hard as their muscles can. With no wish it only resists. */
    private void pull(Lump l) {
        double most = strength[l.part.ordinal()] * DT;
        if (most <= 0) {
            return;
        }
        Lump torso = lumps[TORSO];
        Quat goal = wanted[l.part.ordinal()];
        Vec3 speed = Vec3.ZERO;
        if (goal != null) {
            Quat d = torso.turn.times(goal).times(l.turn.inverse());
            speed = capped(new Vec3(d.x(), d.y(), d.z()).scale(d.w() < 0 ? -18 : 18), 13);
        }
        Vec3 change = speed.sub(l.w.sub(torso.w));
        double size = change.length();
        if (size < 1e-9) {
            return;
        }
        Vec3 axis = change.scale(1 / size);
        Vec3 mine = l.yields(axis);
        Vec3 other = torso.yields(axis);
        double push = Math.min(size / (axis.dot(mine) + axis.dot(other)), most);
        l.w = l.w.add(mine.scale(push));
        torso.w = torso.w.sub(other.scale(push));
    }

    private void want(BodyPart part, Quat goal, double strong) {
        wanted[part.ordinal()] = goal;
        strength[part.ordinal()] = strong;
    }

    /** What they do about it. */
    private void act(Obstacles around) {
        double give = alive ? 0 : dead < 0.4 ? 0.3 : Math.max(0, 0.3 - (dead - 0.4) * 0.5);
        buckled += Vec3.clamp(give - buckled, -0.03, 0.05);
        if (!alive) {
            boolean folding = dead < 0.35;
            for (int i = 1; i < PARTS.length; i++) {
                BodyPart part = PARTS[i];
                Quat goal = folding && part.isLeg() ? Quat.aroundAxis(new Vec3(1, 0, 0), -0.6 - 0.35 * habits[i]) : null;
                want(part, goal, goal != null ? 22 : part.isLeg() ? 3.5 : part.isArm() ? 1.3 : 1.2);
            }
            return;
        }
        Lump torso = lumps[TORSO];
        if (aloft > 0.08) {
            flail(around, torso);
            return;
        }
        double speed = torso.v.length();
        double tense = Vec3.clamp(speed / 4, 0, 1);
        // Sliding, they pull in head and arms. Lying still they are loose
        want(BodyPart.HEAD, Quat.aroundAxis(new Vec3(1, 0, 0), 0.3), 2 + 9 * tense);
        for (BodyPart part : PARTS) {
            if (part.isArm()) {
                want(part, tense > 0.3 ? reaching(new Vec3(part.side() * 0.35, 0.2, 0.9).normalize()) : null, 2 + 14 * tense);
            } else if (part.isLeg()) {
                want(part, tense > 0.3 ? Quat.aroundAxis(new Vec3(1, 0, 0), -0.45 - 0.3 * habits[part.ordinal()]) : null, 4 + 18 * tense);
            }
        }
    }

    /** In the air: arms and legs go round, until the ground comes near. Then the arms go out toward it. */
    private void flail(Obstacles around, Lump torso) {
        Vec3 down = torso.turn.inverse().rotate(torso.v.add(0, -2, 0).normalize());
        double floor = around.floor(torso.at.x() + torso.v.x() * 0.15, torso.at.z() + torso.v.z() * 0.15, torso.at.y() - 0.5);
        boolean close = torso.v.y() < -1 && torso.at.y() - floor < 0.6 - torso.v.y() * 0.2;
        want(BodyPart.HEAD, Quat.aroundAxis(new Vec3(1, 0, 0), close && down.z() > 0 ? -0.4 : 0.35), 14);
        for (BodyPart part : PARTS) {
            double habit = habits[part.ordinal()];
            double beat = age * (8 + 2 * habit) + habit * 3;
            if (part.isArm()) {
                if (close && down.z() > -0.3) {
                    want(part, reaching(down.add(part.side() * 0.45, 0, 0.3).normalize()), 55);
                } else {
                    want(part, Quat.aroundAxis(new Vec3(1, 0, 0), -1.5 - 0.9 * Math.sin(beat))
                            .times(Quat.aroundAxis(new Vec3(0, 0, 1), part.side() * (0.8 + 0.35 * Math.cos(beat)))), 34);
                }
            } else if (part.isLeg()) {
                want(part, Quat.aroundAxis(new Vec3(1, 0, 0), -0.5 - 0.55 * Math.sin(beat * 0.8 + part.side()))
                        .times(Quat.aroundAxis(new Vec3(0, 0, 1), part.side() * 0.2)), 40);
            }
        }
    }

    /** How a limb is turned that points this way, as seen from the torso: first lifted ahead and then out to the side. */
    static Quat reaching(Vec3 way) {
        double lift = Math.atan2(way.z(), -way.y());
        double out = Math.asin(Vec3.clamp(way.x(), -1, 1));
        return Quat.aroundAxis(new Vec3(1, 0, 0), -lift).times(Quat.aroundAxis(new Vec3(0, 0, 1), out));
    }
}
