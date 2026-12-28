package com.conasg.modernwarfare.core.gun;

import com.conasg.modernwarfare.core.vehicle.ShellKind;

/** The guns there are. Lengths of time are in ticks and angles in degrees. */
public enum GunKind {
    /** A short 5.56 mm rifle with a red dot sight. Its model is built by {@code build_rifle.py}. */
    ASSAULT_RIFLE(ShellKind.RIFLE_ROUND, 30, 2, true, 44, 58, 0.09, 2.2, 0.62, 0.26, 1.3);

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
    private static final double CROUCHED = 0.7;

    private final ShellKind round;
    private final int magazine;
    private final int between;
    private final boolean automatic;
    private final int reload;
    private final int reloadEmpty;
    private final double aimed;
    private final double hip;
    private final double kick;
    private final double sway;
    private final double magnification;

    GunKind(ShellKind round, int magazine, int between, boolean automatic, int reload, int reloadEmpty, double aimed, double hip,
            double kick, double sway, double magnification) {
        this.round = round;
        this.magazine = magazine;
        this.between = between;
        this.automatic = automatic;
        this.reload = reload;
        this.reloadEmpty = reloadEmpty;
        this.aimed = aimed;
        this.hip = hip;
        this.kick = kick;
        this.sway = sway;
        this.magnification = magnification;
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

    /** Ticks from one shot to the next. Whole ones, or automatic fire would sound uneven. */
    public int between() {
        return between;
    }

    /** Whether it can go on firing while the trigger is held. */
    public boolean automatic() {
        return automatic;
    }

    /** An empty one takes longer, as its bolt has to go forward again. */
    public int reloadTicks(boolean empty) {
        return empty ? reloadEmpty : reload;
    }

    /** What is heard at this moment of a reload, or null. */
    public ReloadStep stepAt(int tick, boolean empty) {
        for (ReloadStep step : ReloadStep.values()) {
            if (tick == (int) Math.round(step.share() * reload) && (empty || step != ReloadStep.BOLT)) {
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
    public double spread(boolean isAimed, double speed, boolean crouching, boolean inAir) {
        double pace = Math.min(speed / WALK, 1.6);
        double strays = (isAimed ? aimed + WALKING_AIMED * pace : hip + WALKING * pace) + (inAir ? IN_THE_AIR : 0);
        return crouching ? strays * CROUCHED : strays;
    }

    /** How much higher than the line of sight it points, so that the bullet comes down on that line. */
    public double raise() {
        return Math.toDegrees(round.raiseFor(ZERO, 0));
    }
}
