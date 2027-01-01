package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.warhead.PelletStorm;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.DoubleUnaryOperator;
import java.util.random.RandomGenerator;

/**
 * How badly hurt a vehicle is. Every hit lowers its overall health, which decides whether it still runs, and
 * also hurts the part that was struck.
 */
public final class VehicleDamage {

    public enum Condition { WORKING, SMOKING, DISABLED, WRECK }

    /** What comes out of the engine. White is steam and coolant; black is oil, and means it has stopped. */
    public enum Smoke { NONE, WISPS, WHITE, BLACK }

    private static final double SMOKES_BELOW = 0.75;
    private static final double SMOKES_HARD_BELOW = 0.5;
    private static final double STOPS_BELOW = 0.3;
    private static final double BURNS_BELOW = 0.12;
    /** Spilt fuel catches sooner. */
    private static final double BURNS_LEAKING_BELOW = 0.25;
    /** How fast a fire eats it with a dry tank, and what a full one adds. */
    private static final double FIRE_PER_SECOND = 0.0025;
    private static final double FUEL_FIRE_PER_SECOND = 0.002;
    /** A blow that ought to finish it leaves this much and a fire instead, so there is time to get out. */
    private static final double LAST_LEGS = 0.08;
    /** Unless it is this many times what the whole vehicle can take. */
    private static final double OUTRIGHT = 3;
    private static final double WRECK_BURNS_SECONDS = 45;

    /** Pressure, in kPa. Car windows go first; bodywork starts to give long after. */
    private static final double CRACKS_GLASS = 7;
    private static final double BREAKS_GLASS = 20;
    private static final double BENDS_STEEL = 45;
    private static final double WRECKS = 900;

    /** A change of speed in one tick, blocks per second. Rough driving stays about here. */
    static final double HARMLESS_JOLT = 9;
    /** Another vehicle gives way, so the same crash changes the speed of each only half as much as a wall would. */
    private static final double HARMLESS_RAM = 4;

    /** A shot weaker than this only marks the steel, so nobody destroys a truck with arrows. */
    private static final double SKIN = 5;

    /** A tungsten ball, how much of the box round a vehicle is vehicle, and how many are worked out one by one. */
    private static final double PELLET = 12;
    private static final double SOLID = 0.7;
    /** What one does to a track, as a share of what it does to glass. */
    private static final double ON_STEEL = 0.25;
    private static final int MOST_PELLETS = 90;

    /** How near a small shell must burst to break glass or a tyre. */
    private static final double SPLINTERS = 0.8;
    /** What that does to armoured glass, which takes two. */
    private static final double ON_ARMOURED_GLASS = 20;
    /** How many times more pressure armoured glass stands than a car's. */
    private static final double THICK_GLASS = 6;

    /** What a shell does inside armour, as a share of its strength, and how far in it gets. */
    private static final double INSIDE = 0.95;
    private static final double DEPTH = 2.5;
    /** One that is stopped still knocks things about. */
    private static final double KNOCK = 0.02;
    /** How far behind the face of the armour a window can sit, and a track. */
    private static final double SLOT = 1.0;
    private static final double GEAR = 0.4;
    /** What a mine and a stuck charge take of the whole vehicle, and how far around them they break parts. */
    private static final double MINE_ON_ARMOUR = 0.28;
    private static final double MINE_ON_SKIN = 0.80;
    private static final double MINE_REACH = 1.0;
    private static final double BREACH_ON_ARMOUR = 0.45;
    private static final double BREACH_REACH = 1.6;
    /** What a track and its wheels are worth as armour, in millimetres. */
    private static final double RUNNING_GEAR = 15;
    /** A jet or a long dart that has this much left once it is inside breaks something there. */
    private static final double GETS_IN = 0.4;
    /** How far inside it does so, in blocks. */
    private static final double WITHIN = 1.0;

    /**
     * What a shell did.
     *
     * @param part    the part it struck, or -1
     * @param through how well it got through the outside, from 0 to 1
     * @param out     which way the surface it struck faces, in the vehicle's space
     */
    public record Strike(int part, double through, Vec3 out) {
    }

    private final VehicleSpec spec;
    private final double[] parts;
    private int openWindows;
    private double turretTurn;
    private double health;
    private double fire;
    private double fuel = 1;

    public VehicleDamage(VehicleSpec spec) {
        this.spec = spec;
        this.parts = new double[spec.parts().size()];
        this.health = spec.health();
        this.openWindows = WindowSpec.asNew(spec);
        for (int i = 0; i < parts.length; i++) {
            parts[i] = spec.parts().get(i).toughness();
        }
    }

    /** How full the tank is, from 0 to 1. Fuel feeds a fire. */
    public void setFuel(double share) {
        fuel = share;
    }

    /** From 1, as new, to 0. */
    public double health() {
        return health / spec.health();
    }

    /** From 1, as new, to 0, broken. */
    public double part(int i) {
        return parts[i] / spec.parts().get(i).toughness();
    }

    public boolean isBroken(int i) {
        return parts[i] <= 0;
    }

    public boolean isUnhurt() {
        return worst() < 0 && health >= spec.health();
    }

    public Condition condition() {
        double h = health();
        return h <= 0 ? Condition.WRECK : h <= STOPS_BELOW ? Condition.DISABLED
                : h <= SMOKES_BELOW ? Condition.SMOKING : Condition.WORKING;
    }

    public Smoke smoke() {
        double h = health();
        for (int i = 0; i < parts.length; i++) {
            if (spec.parts().get(i).kind() == PartSpec.Kind.ENGINE) {
                h = Math.min(h, part(i) >= 0.7 ? 1 : part(i) >= 0.35 ? SMOKES_BELOW - 0.01 : SMOKES_HARD_BELOW - 0.01);
            }
        }
        return h < STOPS_BELOW ? Smoke.BLACK : h < SMOKES_HARD_BELOW ? Smoke.WHITE
                : h < SMOKES_BELOW ? Smoke.WISPS : Smoke.NONE;
    }

    public boolean isWreck() {
        return health <= 0;
    }

    public boolean isBurning() {
        return fire > 0;
    }

    /** How much of its pull the engine has left. */
    public double power() {
        if (health() <= STOPS_BELOW) {
            return 0;
        }
        double power = 0;
        int engines = 0;
        for (int i = 0; i < parts.length; i++) {
            if (spec.parts().get(i).kind() == PartSpec.Kind.ENGINE) {
                power += isBroken(i) ? 0 : 0.35 + 0.65 * part(i);
                engines++;
            }
        }
        return engines == 0 ? 1 : power / engines;
    }

    /**
     * How unevenly the engines pull: 1 with all on the right stopped, -1 with all on the left, and 0 if both sides pull
     * alike or the engine sits in the middle.
     */
    public double lopsided() {
        double pull = 0;
        double most = 0;
        for (int i = 0; i < parts.length; i++) {
            PartSpec part = spec.parts().get(i);
            if (part.kind() == PartSpec.Kind.ENGINE) {
                double across = part.box().middle().x();
                pull += isBroken(i) ? 0 : across * (0.35 + 0.65 * part(i));
                most += Math.abs(across) / 2;
            }
        }
        return most < 0.5 || health() <= STOPS_BELOW ? 0 : pull / most;
    }

    /** Whether every part of a kind is gone. */
    public boolean isLost(PartSpec.Kind kind) {
        // Two rotors share the load and turn through each other, so it cannot fly on with one
        boolean needsAll = kind == PartSpec.Kind.ROTOR && spec.rotor().filter(RotorSpec::tandem).isPresent();
        boolean any = false;
        for (int i = 0; i < parts.length; i++) {
            if (spec.parts().get(i).kind() == kind) {
                if (isBroken(i)) {
                    any = true;
                } else if (!needsAll) {
                    return false;
                }
            }
        }
        return any;
    }

    /** Whether a wing is gone. */
    public boolean isWingLost(boolean left) {
        return isLost(PartSpec.Kind.WING, left);
    }

    /** Whether the air is out of a boat's tube. */
    public boolean isTubeLost(boolean left) {
        return isLost(PartSpec.Kind.TUBE, left);
    }

    private boolean isLost(PartSpec.Kind kind, boolean left) {
        for (int i = 0; i < parts.length; i++) {
            PartSpec part = spec.parts().get(i);
            if (part.kind() == kind && part.wheel() == (left ? 0 : 1) && isBroken(i)) {
                return true;
            }
        }
        return false;
    }

    /** Wear on every part of a kind, such as a rotor that has struck something. */
    public void wear(PartSpec.Kind kind, double amount) {
        for (int i = 0; i < parts.length; i++) {
            if (spec.parts().get(i).kind() == kind) {
                hurtPart(i, amount);
            }
        }
    }

    /** One bit for each wheel whose tyre is gone, or whose track is. */
    public int flatWheels() {
        int flat = 0;
        for (int i = 0; i < parts.length; i++) {
            if (spec.parts().get(i).kind() == PartSpec.Kind.WHEEL && (isBroken(i) || isWreck())) {
                flat |= 1 << spec.parts().get(i).wheel();
            } else if (spec.parts().get(i).kind() == PartSpec.Kind.TRACK && (isBroken(i) || isWreck())) {
                for (int w = spec.parts().get(i).wheel(); w < spec.wheels().size(); w += 2) {
                    flat |= 1 << w;
                }
            }
        }
        return flat;
    }

    /** @param mask one bit for each of the spec's windows. Glass that is wound down cannot be hit, nor behind a shutter. */
    public void setOpenWindows(int mask) {
        openWindows = mask;
    }

    /** Which way the turret points, in degrees. Its armour and windows go with it. */
    public void setTurretTurn(double degrees) {
        turretTurn = degrees;
    }

    double turretTurn() {
        return turretTurn;
    }

    /** Glass that is wound down, or behind a steel shutter. */
    private boolean isOutOfReach(int part) {
        WindowSpec window = spec.window(spec.parts().get(part));
        if (window == null) {
            return false;
        }
        boolean open = (openWindows & 1 << spec.fittings().windows().indexOf(window)) != 0;
        return window.shutter() != open;
    }

    /** How far along a line it meets a part, wherever the turret has taken that. */
    private double metAt(int part, Vec3 from, Vec3 toward) {
        PartSpec it = spec.parts().get(part);
        double turn = spec.isOnTurret(it) ? turretTurn : 0;
        return it.box().grow(0.04).enteredAt(spec.unswung(from, turn), TurretSpec.turned(toward, -turn));
    }

    // --- Being hurt ----------------------------------------------------------------------------

    /**
     * Something small and fast. Hurts whatever part it meets first; bodywork stops the rest.
     *
     * @param from   where it came from, in the vehicle's space
     * @param toward which way it was going
     * @return the part struck, or -1
     */
    public int hit(Vec3 from, Vec3 toward, double amount) {
        int struck = partAlong(from, toward);
        PartSpec.Kind kind = struck < 0 ? null : spec.parts().get(struck).kind();
        if (spec.fittings().armoured()) {
            if (kind == PartSpec.Kind.TRACK) {
                hurtPart(struck, amount - SKIN);
            }
            return struck;
        }
        boolean soft = isSoft(kind);
        double through = Math.max(0, amount - SKIN);
        if (struck >= 0) {
            hurtPart(struck, soft ? amount : through);
        }
        hurt(kind == PartSpec.Kind.WINDOW ? 0 : through * 0.25);
        return struck;
    }

    /** A shell or bullet. Thin bodywork hardly slows one; armour stops it unless it is strong enough there. */
    public Strike shell(Vec3 from, Vec3 toward, ShellKind shell) {
        Armour armour = spec.fittings().armour().orElse(null);
        if (armour == null) {
            if (shell.blasts()) {
                hurt(shell.onVehicles());
            }
            return new Strike(hit(from, toward, shell.onVehicles()), 1, toward.scale(-1));
        }
        Face face = faceAlong(from, toward);
        int outside = -1;
        int inside = -1;
        double nearest = Double.POSITIVE_INFINITY;
        double deepest = face.at + DEPTH;
        for (int i = 0; i < parts.length; i++) {
            double at = isOutOfReach(i) ? Double.POSITIVE_INFINITY : metAt(i, from, toward);
            if (isBehindArmour(spec.parts().get(i).kind())) {
                if (at < deepest) {
                    deepest = at;
                    inside = i;
                }
            } else if (at < nearest && at < face.at + (isGlass(i) ? SLOT : GEAR) && !(isGlass(i) && isBroken(i))) {
                nearest = at;
                outside = i;
            }
        }
        int broken = brokenVitals();
        double extra = 0;
        if (outside >= 0) {
            hurtPart(outside, shell.onVehicles());
            if (!isGlass(outside)) {
                extra = RUNNING_GEAR;
            } else if (!shell.stopsTanks()) {
                return new Strike(outside, isBroken(outside) && shell.pierces() > armour.side() ? 1 : 0, face.out);
            }
        }
        double turn = face.turret ? turretTurn : 0;
        double through = armour.through(TurretSpec.turned(face.out, -turn), TurretSpec.turned(toward, -turn), extra, shell.pierces());
        if (inside >= 0) {
            hurtPart(inside, shell.onVehicles() * through);
        }
        hurt(shell.isBullet() ? 0 : shell.onVehicles() * Math.max(KNOCK, INSIDE * through));
        if (shell.stopsTanks() && through >= GETS_IN) {
            if (!armour.isTank() || face.out.y() > 0.5) { // under the roof of a tank there is nothing but its crew and its rounds
                knockOut();
            } else if (brokenVitals() == broken) {
                breakNearest(from.add(toward.scale(face.at + WITHIN)));
            }
        }
        return new Strike(outside >= 0 ? outside : through > 0 ? inside : -1, through, face.out);
    }

    /** Whether a vehicle cannot drive or fight as before without it. */
    private static boolean isVital(PartSpec.Kind kind) {
        return isBehindArmour(kind) || kind == PartSpec.Kind.TRACK;
    }

    private int brokenVitals() {
        int broken = 0;
        for (int i = 0; i < parts.length; i++) {
            broken += isVital(spec.parts().get(i).kind()) && isBroken(i) ? 1 : 0;
        }
        return broken;
    }

    /** Nothing in it works any more and it is on fire, but there is a moment left to get out. */
    private void knockOut() {
        for (int i = 0; i < parts.length; i++) {
            PartSpec.Kind kind = spec.parts().get(i).kind();
            if (kind == PartSpec.Kind.ENGINE || kind == PartSpec.Kind.TURRET) {
                hurtPart(i, spec.parts().get(i).toughness());
            }
        }
        if (!isBurning()) { // or this shot has done enough already
            hurt(spec.health());
        }
    }

    /** Breaks whatever matters most closely to a place inside. */
    private void breakNearest(Vec3 at) {
        int nearest = -1;
        double away = Double.POSITIVE_INFINITY;
        for (int i = 0; i < parts.length; i++) {
            PartSpec part = spec.parts().get(i);
            if (isVital(part.kind()) && !isBroken(i) && !isOutOfReach(i)) {
                double here = part.box().distance(spec.unswung(at, spec.isOnTurret(part) ? turretTurn : 0));
                if (here < away) {
                    away = here;
                    nearest = i;
                }
            }
        }
        if (nearest >= 0) {
            hurtPart(nearest, spec.parts().get(nearest).toughness());
        }
    }

    /** A piece of the outside: how far along the line it is, which way it faces, and whether it turns. */
    private record Face(double at, Vec3 out, boolean turret) {
    }

    /** Glass, and anything with air in it. */
    private static boolean isSoft(PartSpec.Kind kind) {
        return kind == PartSpec.Kind.WINDOW || kind == PartSpec.Kind.WHEEL || kind == PartSpec.Kind.TUBE;
    }

    private boolean isGlass(int part) {
        return spec.parts().get(part).kind() == PartSpec.Kind.WINDOW;
    }

    private static boolean isBehindArmour(PartSpec.Kind kind) {
        return kind == PartSpec.Kind.ENGINE || kind == PartSpec.Kind.FUEL_TANK || kind == PartSpec.Kind.TURRET;
    }

    private Face faceAlong(Vec3 from, Vec3 toward) {
        Box turret = turretBox();
        Face face = new Face(Double.POSITIVE_INFINITY, toward.scale(-1), false);
        for (Box box : spec.hull()) {
            boolean turns = box.equals(turret);
            double turn = turns ? turretTurn : 0;
            Vec3 start = spec.unswung(from, turn);
            Vec3 way = TurretSpec.turned(toward, -turn);
            double at = box.enteredAt(start, way);
            if (at < face.at) {
                face = new Face(at, TurretSpec.turned(box.sideAt(start.add(way.scale(at))), turn), turns);
            }
        }
        // Past the corner of the turret's real shape, or already inside
        return face.at < Double.POSITIVE_INFINITY ? face : new Face(0, spec.bounds().sideAt(from), false);
    }

    /** The turret's piece of the hull, with it facing forwards. Null if there is no turret. */
    private Box turretBox() {
        return spec.parts().stream().filter(p -> p.kind() == PartSpec.Kind.TURRET).map(PartSpec::box).findFirst().orElse(null);
    }

    /** Splinters from a small shell that burst here, in the vehicle's space. Glass and tyres near it go. */
    public void splinters(Vec3 at) {
        for (int i = 0; i < parts.length; i++) {
            PartSpec part = spec.parts().get(i);
            boolean soft = isSoft(part.kind());
            if (soft && part.box().distance(spec.unswung(at, spec.isOnTurret(part) ? turretTurn : 0)) < SPLINTERS) {
                hurtPart(i, spec.fittings().armoured() && part.kind() == PartSpec.Kind.WINDOW ? ON_ARMOURED_GLASS : part.toughness());
            }
        }
    }

    /**
     * An explosion.
     *
     * @param at       where, in the vehicle's space
     * @param pressure kPa at a distance in blocks
     */
    public void blast(Vec3 at, DoubleUnaryOperator pressure) {
        double nearest = Double.MAX_VALUE;
        double steel = 0;
        Box turret = turretBox();
        for (Box box : spec.hull()) {
            double turn = box.equals(turret) ? turretTurn : 0;
            Vec3 from = spec.unswung(at, turn);
            if (box.distance(from) < nearest) {
                nearest = box.distance(from);
                steel = spec.fittings().armour().map(armour -> armour.thickness(box.sideToward(from))).orElse(0.0);
            }
        }
        double strain = strain(pressure.applyAsDouble(nearest), steel);
        double glass = spec.fittings().armoured() ? THICK_GLASS : 1;
        for (int i = 0; i < parts.length; i++) {
            PartSpec part = spec.parts().get(i);
            double here = pressure.applyAsDouble(part.box().distance(spec.unswung(at, spec.isOnTurret(part) ? turretTurn : 0)));
            hurtPart(i, part.kind() == PartSpec.Kind.WINDOW
                    ? part.toughness() * Math.max(0, here / glass - CRACKS_GLASS) / (BREAKS_GLASS - CRACKS_GLASS)
                    : spec.health() * strain(here, isBehindArmour(part.kind()) ? steel : 0) * 0.35);
        }
        hurt(spec.health() * strain);
    }

    /**
     * What share of the bodywork a pressure ruins.
     *
     * @param steel its armour, in millimetres
     */
    private static double strain(double kPa, double steel) {
        double bends = BENDS_STEEL * (1 + steel / 15);
        double wrecks = WRECKS * (1 + steel / 30);
        return kPa <= bends ? 0 : Math.pow((kPa - bends) / (wrecks - bends), 0.6);
    }

    /**
     * A sudden change of speed, such as from a wall or the ground.
     *
     * @param change in the vehicle's space, so it points away from what was hit
     * @return how hard it was for those inside, in blocks per second. 0 if nobody would mind
     */
    public double jolt(Vec3 change) {
        return jolt(change, false);
    }

    /** @param rammed whether another vehicle did it, or was hit */
    public double jolt(Vec3 change, boolean rammed) {
        double hard = change.length() - (rammed ? HARMLESS_RAM : HARMLESS_JOLT);
        if (hard <= 0) {
            return 0;
        }
        double damage = spec.health() * 0.0045 * Math.pow(hard, 1.7);
        Vec3 struck = change.scale(-1 / change.length());
        Box b = spec.bounds();
        Vec3 middle = new Vec3((b.minX() + b.maxX()) / 2, (b.minY() + b.maxY()) / 2, (b.minZ() + b.maxZ()) / 2);
        for (int i = 0; i < parts.length; i++) {
            Vec3 way = spec.parts().get(i).box().middle().sub(middle);
            double facing = way.normalize().dot(struck);
            if (facing > 0.3) {
                hurtPart(i, damage * facing);
            }
        }
        hurt(damage);
        return hard;
    }

    /**
     * A missile bursts beside it. What the pieces strike is luck, and so is what stops working.
     *
     * @param from   where, in the vehicle's space
     * @param pieces how many come its way
     */
    public void shrapnel(Vec3 from, int pieces, double each, RandomGenerator random) {
        List<Box> hull = spec.hull();
        double[] sizes = hull.stream().mapToDouble(b -> (b.maxX() - b.minX() + 1) * (b.maxZ() - b.minZ() + 1) * (b.maxY() - b.minY() + 1)).toArray();
        double all = Arrays.stream(sizes).sum();
        for (int i = 0; i < pieces; i++) {
            double pick = random.nextDouble() * all;
            int at = 0;
            while (at < sizes.length - 1 && pick > sizes[at]) {
                pick -= sizes[at++];
            }
            // As much of it finds something that matters as only the skin
            boolean vital = random.nextBoolean();
            Box b = vital ? spec.parts().get(random.nextInt(parts.length)).box() : hull.get(at).grow(0.3);
            Vec3 aim = new Vec3(within(b.minX(), b.maxX(), random), within(b.minY(), b.maxY(), random), within(b.minZ(), b.maxZ(), random));
            hit(from, aim.sub(from).normalize(), each * random.nextDouble(0.5, 1.5));
        }
    }

    /**
     * A {@link PelletStorm} breaks over it. Bodywork and thin steel let the balls through, and the roof of a tank only where they
     * come straight down on it from close by.
     *
     * @param from where it burst, in the vehicle's space
     * @return how much got in to the crew behind armour: the balls, each counted by what it had left. 0 for a vehicle without any
     */
    public double pellets(Vec3 from, RandomGenerator random) {
        Box whole = spec.bounds();
        Vec3 to = whole.middle().sub(from);
        int struck = PelletStorm.roll(PelletStorm.onBox(to, whole.maxX() - whole.minX(), whole.maxZ() - whole.minZ(), whole.maxY() - whole.minY()) * SOLID, random);
        // No vehicle gets worse for more than this many, each worth more then
        int count = Math.min(struck, MOST_PELLETS);
        double worth = count == 0 ? 0 : Math.min(2, struck / (double) count);
        boolean burning = isBurning(); // one burst sets it alight at worst, so that there is time to get out
        Armour armour = spec.fittings().armour().orElse(null);
        if (armour == null) {
            for (int i = 0; i < count && (burning || !isBurning()); i++) {
                shrapnel(from, 1, PELLET * worth, random);
            }
            return 0;
        }
        double inside = 0;
        List<Box> hull = spec.hull();
        for (int i = 0; i < count; i++) {
            Box b = random.nextBoolean() ? spec.parts().get(random.nextInt(parts.length)).box() : hull.get(random.nextInt(hull.size()));
            Vec3 aim = new Vec3(within(b.minX(), b.maxX(), random), within(b.minY(), b.maxY(), random), within(b.minZ(), b.maxZ(), random));
            inside += pellet(from, aim.sub(from).normalize(), worth, burning || !isBurning());
        }
        return inside;
    }

    /** One that meets armour, or what is mounted outside it. */
    private double pellet(Vec3 from, Vec3 toward, double worth, boolean hurts) {
        Face face = faceAlong(from, toward);
        int outside = -1;
        int behind = -1;
        double nearest = Double.POSITIVE_INFINITY;
        double deepest = face.at + DEPTH;
        for (int i = 0; i < parts.length; i++) {
            double at = isOutOfReach(i) ? Double.POSITIVE_INFINITY : metAt(i, from, toward);
            if (isBehindArmour(spec.parts().get(i).kind())) {
                if (at < deepest) {
                    deepest = at;
                    behind = i;
                }
            } else if (at < nearest && at < face.at + (isGlass(i) ? SLOT : GEAR)) {
                nearest = at;
                outside = i;
            }
        }
        if (outside >= 0) {
            hurtPart(outside, PELLET * worth * (isSoft(spec.parts().get(outside).kind()) ? 1 : ON_STEEL));
            return 0;
        }
        double turn = face.turret ? turretTurn : 0;
        double through = spec.fittings().armour().orElseThrow().through(TurretSpec.turned(face.out, -turn), TurretSpec.turned(toward, -turn), 0,
                PelletStorm.pierces(face.at < Double.POSITIVE_INFINITY ? face.at : 0));
        if (!hurts) {
            return through * worth;
        }
        if (behind >= 0) {
            hurtPart(behind, PELLET * worth * through);
        }
        hurt(PELLET * worth * through * INSIDE);
        return through * worth;
    }

    private static double within(double low, double high, RandomGenerator random) {
        return low + (high - low) * random.nextDouble();
    }

    /**
     * A wheel has rolled over a mine.
     *
     * @param big one made for vehicles. A small one only bursts a tyre
     */
    public void mine(int wheel, boolean big) {
        Vec3 under = spec.wheels().get(wheel).hub();
        for (int i = 0; i < parts.length; i++) {
            PartSpec part = spec.parts().get(i);
            boolean tyre = part.kind() == PartSpec.Kind.WHEEL
                    && (part.wheel() == wheel || (big && spec.wheels().get(part.wheel()).hub().distance(under) < MINE_REACH));
            boolean track = big && part.kind() == PartSpec.Kind.TRACK && part.wheel() == wheel % 2;
            if (tyre || track) {
                hurtPart(i, part.toughness());
            }
        }
        hurt(spec.health() * (big ? spec.fittings().armoured() ? MINE_ON_ARMOUR : MINE_ON_SKIN : 0.02));
    }

    /** A charge stuck to its outside goes off there. */
    public void breach(Vec3 at) {
        for (int i = 0; i < parts.length; i++) {
            double away = spec.parts().get(i).box().distance(at);
            hurtPart(i, spec.parts().get(i).toughness() * 1.5 * Math.max(0, 1 - away / BREACH_REACH));
        }
        hurt(spec.health() * (spec.fittings().armoured() ? BREACH_ON_ARMOUR : 1.2));
    }

    /** Nothing is left to save. */
    public void finish() {
        hurt(OUTRIGHT * spec.health());
    }

    /** Fire or lava around it. */
    public void scorch(double amount) {
        hurt(amount);
    }

    private void hurtPart(int i, double amount) {
        if (amount <= 0 || isBroken(i) || isOutOfReach(i)) {
            return;
        }
        parts[i] = Math.max(0, parts[i] - amount);
    }

    private void hurt(double amount) {
        if (amount <= 0 || isWreck()) {
            return;
        }
        double least = isBurning() || amount >= OUTRIGHT * spec.health() ? 0
                : Math.min(health, LAST_LEGS * spec.health());
        health = Math.max(least, health - amount);
        if (isWreck()) {
            Arrays.fill(parts, 0);
            fire = WRECK_BURNS_SECONDS;
        } else if (health() < (isLeaking() ? BURNS_LEAKING_BELOW : BURNS_BELOW)) {
            fire = WRECK_BURNS_SECONDS;
        }
    }

    /** Whether there is a hole in the tank and something left to come out. */
    public boolean isLeaking() {
        return fuel > 0 && isHoled();
    }

    /** Whether the tank can hold anything. */
    public boolean isHoled() {
        for (int i = 0; i < parts.length; i++) {
            if (spec.parts().get(i).kind() == PartSpec.Kind.FUEL_TANK && isBroken(i)) {
                return true;
            }
        }
        return false;
    }

    /** A tick goes by. A fire eats the vehicle until something puts it out, then burns down in the wreck. */
    public void tick(boolean wet) {
        if (fire <= 0) {
            return;
        }
        if (wet) {
            fire = 0;
        } else if (isWreck()) {
            fire = Math.max(0, fire - 0.05);
        } else {
            hurt(spec.health() * (FIRE_PER_SECOND + FUEL_FIRE_PER_SECOND * fuel) * 0.05);
        }
    }

    // --- Being mended --------------------------------------------------------------------------

    /**
     * A little work with a wrench: on the part being looked at, else on the worst one, else on the bodywork.
     *
     * @return the part worked on, or -1
     */
    public int repair(Vec3 from, Vec3 toward, double amount) {
        if (isWreck() || isBurning()) {
            return -1;
        }
        int at = partAlong(from, toward);
        if (at < 0 || part(at) >= 1) {
            at = worst();
        }
        if (at >= 0) {
            parts[at] = Math.min(spec.parts().get(at).toughness(), parts[at] + amount);
        } else {
            health = Math.min(spec.health(), health + amount);
        }
        return at;
    }

    private int worst() {
        int worst = -1;
        for (int i = 0; i < parts.length; i++) {
            if (part(i) < 1 && (worst < 0 || part(i) < part(worst))) {
                worst = i;
            }
        }
        return worst;
    }

    /** The first part a line meets, or -1. */
    private int partAlong(Vec3 from, Vec3 toward) {
        int first = -1;
        double nearest = Double.MAX_VALUE;
        for (int i = 0; i < parts.length; i++) {
            if (isOutOfReach(i)) {
                continue;
            }
            double t = metAt(i, from, toward);
            if (t < nearest) {
                nearest = t;
                first = i;
            }
        }
        return first;
    }

    // --- Saving and sending --------------------------------------------------------------------

    /** Health and parts in thousandths, and the seconds of fire left. */
    public List<Integer> packed() {
        List<Integer> out = new ArrayList<>();
        out.add((int) Math.ceil(health() * 1000));
        out.add((int) Math.ceil(fire));
        for (int i = 0; i < parts.length; i++) {
            out.add((int) Math.ceil(part(i) * 1000));
        }
        return out;
    }

    public void unpack(List<Integer> in) {
        if (in.size() != parts.length + 2) {
            return; // saved by a version with other parts
        }
        health = spec.health() * Vec3.clamp(in.get(0) / 1000.0, 0, 1);
        fire = Math.max(0, in.get(1));
        for (int i = 0; i < parts.length; i++) {
            parts[i] = spec.parts().get(i).toughness() * Vec3.clamp(in.get(i + 2) / 1000.0, 0, 1);
        }
    }
}
