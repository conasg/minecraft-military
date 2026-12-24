package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.DoubleUnaryOperator;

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
    private static final double HARMLESS_JOLT = 9;
    /** Another vehicle gives way, so the same crash changes the speed of each only half as much as a wall would. */
    private static final double HARMLESS_RAM = 4;

    /** A shot weaker than this only marks the steel, so nobody destroys a truck with arrows. */
    private static final double SKIN = 5;

    /** How near a small shell must burst to break glass or a tyre. */
    private static final double SPLINTERS = 0.8;

    private final VehicleSpec spec;
    private final double[] parts;
    private int openWindows;
    private double health;
    private double fire;
    private double fuel = 1;

    public VehicleDamage(VehicleSpec spec) {
        this.spec = spec;
        this.parts = new double[spec.parts().size()];
        this.health = spec.health();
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
        double power = 1;
        for (int i = 0; i < parts.length; i++) {
            PartSpec.Kind kind = spec.parts().get(i).kind();
            if (kind == PartSpec.Kind.ENGINE) {
                power *= isBroken(i) ? 0 : 0.35 + 0.65 * part(i);
            }
        }
        return power;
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

    /** @param mask one bit for each of the spec's windows. Glass that is wound down cannot be hit. */
    public void setOpenWindows(int mask) {
        openWindows = mask;
    }

    private boolean isLowered(int part) {
        if (openWindows == 0 || spec.parts().get(part).kind() != PartSpec.Kind.WINDOW) {
            return false;
        }
        for (int i = 0; i < spec.fittings().windows().size(); i++) {
            if ((openWindows & 1 << i) != 0 && spec.fittings().windows().get(i).id().equals(spec.parts().get(part).id())) {
                return true;
            }
        }
        return false;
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
        boolean soft = kind == PartSpec.Kind.WINDOW || kind == PartSpec.Kind.WHEEL;
        double through = Math.max(0, amount - SKIN);
        if (struck >= 0) {
            hurtPart(struck, soft ? amount : through);
        }
        hurt(kind == PartSpec.Kind.WINDOW ? 0 : through * 0.25);
        return struck;
    }

    /** Splinters from a small shell that burst here, in the vehicle's space. Glass and tyres near it go. */
    public void splinters(Vec3 at) {
        for (int i = 0; i < parts.length; i++) {
            PartSpec part = spec.parts().get(i);
            boolean soft = part.kind() == PartSpec.Kind.WINDOW || part.kind() == PartSpec.Kind.WHEEL;
            if (soft && part.box().distance(at) < SPLINTERS) {
                hurtPart(i, part.toughness());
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
        for (Box box : spec.hull()) {
            nearest = Math.min(nearest, box.distance(at));
        }
        double strain = strain(pressure.applyAsDouble(nearest));
        for (int i = 0; i < parts.length; i++) {
            PartSpec part = spec.parts().get(i);
            double here = pressure.applyAsDouble(part.box().distance(at));
            hurtPart(i, part.kind() == PartSpec.Kind.WINDOW
                    ? part.toughness() * Math.max(0, here - CRACKS_GLASS) / (BREAKS_GLASS - CRACKS_GLASS)
                    : spec.health() * strain(here) * 0.35);
        }
        hurt(spec.health() * strain);
    }

    /** What share of the bodywork a pressure ruins. */
    private static double strain(double kPa) {
        return kPa <= BENDS_STEEL ? 0 : Math.pow((kPa - BENDS_STEEL) / (WRECKS - BENDS_STEEL), 0.6);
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

    /** Fire or lava around it. */
    public void scorch(double amount) {
        hurt(amount);
    }

    private void hurtPart(int i, double amount) {
        if (amount <= 0 || isBroken(i) || isLowered(i)) {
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
            if (isLowered(i)) {
                continue;
            }
            double t = spec.parts().get(i).box().grow(0.04).enteredAt(from, toward);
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
