package com.conasg.modernwarfare.core.gun;

import com.conasg.modernwarfare.core.vehicle.ShellKind;

/** The guns there are. Lengths of time are in ticks and angles in degrees. */
public enum GunKind {
    /** A short 5.56 mm rifle with a red dot sight. Its model is built by {@code build_rifle.py}. */
    ASSAULT_RIFLE(ShellKind.RIFLE_ROUND, 30, 2, Fire.EITHER, 44, 58, 0.09, 2.2, 0.62, 0.26, 1.3, 4, 0.72, 0.5),
    /**
     * A 5.56 mm gun fed from a belt in a box, 800 shots a minute. It is hard to hold standing up and steady once it lies on
     * something. Its model is built by {@code build_machine_gun.py}.
     */
    LIGHT_MACHINE_GUN(ShellKind.RIFLE_ROUND, 200, 1.5, Fire.AUTOMATIC, 120, 140, 0.20, 3.2, 0.95, 0.62, 1.3, 8, 0.45, 0.16);

    /** How it can fire. */
    private enum Fire {
        AUTOMATIC, EITHER
    }


    /** A shot to the head does this many times as much. */
    public static final double HEAD = 2.0;
    /** The sight is set for this distance. */
    private static final double ZERO = 60;
    /** How fast somebody walks, in blocks per second. */
    private static final double WALK = 4.3;
    /** What moving at a walk adds, from the shoulder and from the hip. */
    private static final double WALKING_AIMED = 0.55;
    private static final double WALKING = 1.3;
    private static final double IN_THE_AIR = 2.5;

    private final ShellKind round;
    private final int magazine;
    private final double between;
    private final Fire fire;
    private final int reload;
    private final int reloadEmpty;
    private final double aimed;
    private final double hip;
    private final double kick;
    private final double sway;
    private final double magnification;
    private final int aimTicks;
    private final double crouched;
    private final double rested;

    GunKind(ShellKind round, int magazine, double between, Fire fire, int reload, int reloadEmpty, double aimed, double hip,
            double kick, double sway, double magnification, int aimTicks, double crouched, double rested) {
        this.round = round;
        this.magazine = magazine;
        this.between = between;
        this.fire = fire;
        this.reload = reload;
        this.reloadEmpty = reloadEmpty;
        this.aimed = aimed;
        this.hip = hip;
        this.kick = kick;
        this.sway = sway;
        this.magnification = magnification;
        this.aimTicks = aimTicks;
        this.crouched = crouched;
        this.rested = rested;
    }

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public ShellKind round() {
        return round;
    }

    /** How many rounds it holds. */
    public int magazine() {
        return magazine;
    }

    /**
     * Ticks from one shot to the next. If they are not whole ones, each shot can not have a sound of its own, or the gun would
     * limp: see {@link #soundsAsOne()}.
     */
    public double between() {
        return between;
    }

    /** Whether a burst is to be heard as one sound that goes round. */
    public boolean soundsAsOne() {
        return between != Math.rint(between);
    }

    /** Whether it can also be set to a single shot for each pull. */
    public boolean hasSingle() {
        return fire == Fire.EITHER;
    }

    public boolean isBeltFed() {
        return this == LIGHT_MACHINE_GUN;
    }

    /** Ticks until the sight is at the eye. */
    public int aimTicks() {
        return aimTicks;
    }

    /** How much of the kick and of the straying is left with this support. */
    public double unsteady(Support support) {
        return switch (support) {
            case STANDING -> 1;
            case CROUCHED -> crouched;
            case RESTED -> rested;
        };
    }

    /** An empty one takes longer, as its bolt has to go forward again. */
    public int reloadTicks(boolean empty) {
        return empty ? reloadEmpty : reload;
    }

    /** What is heard at this moment of a reload, or null. */
    public ReloadStep stepAt(int tick, boolean empty) {
        for (ReloadStep step : ReloadStep.values()) {
            if (!Double.isNaN(step.share(this)) && tick == (int) Math.round(step.share(this) * reload) && (empty || step != ReloadStep.BOLT)) {
                return step;
            }
        }
        return null;
    }

    /** How far up it kicks with each shot. */
    public double kick() {
        return kick;
    }

    /** How far to either side it may kick. */
    public double sway() {
        return sway;
    }

    /** How much larger things look through its sight. */
    public double magnification() {
        return magnification;
    }

    /**
     * How far a bullet may stray from where the gun points.
     *
     * @param speed over the ground, in blocks per second
     */
    public double spread(boolean isAimed, double speed, Support support, boolean inAir) {
        double pace = Math.min(speed / WALK, 1.6);
        double strays = (isAimed ? aimed + WALKING_AIMED * pace : hip + WALKING * pace) + (inAir ? IN_THE_AIR : 0);
        return strays * unsteady(support);
    }

    /** How much higher than the line of sight it points, so that the bullet comes down on that line. */
    public double raise() {
        return Math.toDegrees(round.raiseFor(ZERO, 0));
    }
}
