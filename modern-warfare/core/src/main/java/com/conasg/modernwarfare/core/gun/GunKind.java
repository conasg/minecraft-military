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
    LIGHT_MACHINE_GUN(ShellKind.RIFLE_ROUND, 200, 1.5, Fire.AUTOMATIC, 120, 140, 0.20, 3.2, 0.95, 0.62, 1.3, 8, 0.45, 0.16),
    /**
     * A 7.62 mm rifle with a scope that zooms, one shot for each pull. What it points at wanders with the breath and the pulse.
     * Its model is built by {@code build_marksman_rifle.py}.
     */
    MARKSMAN_RIFLE(ShellKind.MARKSMAN_ROUND, 20, 4, Fire.SINGLE, 50, 64, 0.03, 4.0, 1.7, 0.45, 4, 7, 0.42, 0.1),
    /**
     * A tube with one rocket in it, thrown away once that is gone. It is fired from the shoulder only, and what comes out behind is
     * as dangerous as what comes out in front: {@link BackBlast}. Its model is built by {@code build_anti_tank_launcher.py}.
     */
    ANTI_TANK_LAUNCHER(ShellKind.ANTI_TANK_ROCKET, 1, 20, Fire.SINGLE, 1, 1, 0.08, 5.0, 0.7, 0.4, 1.2, 10, 0.6, 0.35),
    /**
     * A sight with a thermal camera, on a tube with a missile that finds its own way. The sight is kept and the tube thrown away.
     * It fires only at what it has locked on to: {@link SeekerLock}. Its model is built by {@code build_javelin.py}.
     */
    JAVELIN(ShellKind.JAVELIN, 1, 20, Fire.SINGLE, 90, 90, 0, 5.0, 0.35, 0.2, 4, 14, 0.6, 0.35),
    /**
     * A gripstock with an open ring sight and IFF antenna, on a tube with a heat-seeking missile against aircraft and drones.
     * The gripstock is kept and the tube thrown away. Its model is built by {@code build_stinger.py}.
     */
    STINGER(ShellKind.STINGER, 1, 20, Fire.SINGLE, 80, 80, 0, 5.0, 0.35, 0.2, 1.5, 12, 0.6, 0.35),
    /**
     * It has the shape of a rifle and fires nothing: as long as the trigger is held it drowns out the radio of a drone in front of
     * it, {@link com.conasg.modernwarfare.core.jammer.JammerBeam}. Its magazine is a battery and its rounds are the charge. Its
     * model is built by {@code build_drone_jammer.py}.
     */
    DRONE_JAMMER(null, 120, 0, Fire.AUTOMATIC, 52, 66, 0, 0, 0, 0, 1.5, 6, 0.6, 0.35);

    /** How it can fire. */
    private enum Fire {
        AUTOMATIC, SINGLE, EITHER
    }


    /** A drone jammer uses up one part of its battery in this many ticks, so that a full one lasts for a minute. */
    public static final int JAMMER_TICKS = 10;
    /** A shot to the head does this many times as much. */
    public static final double HEAD = 2.0;
    /** Sights are set for these distances: a red dot, and a scope, which has marks for farther ones. */
    private static final double ZERO = 60;
    private static final double SCOPE_ZERO = 100;
    /** What a scope can be set to. */
    private static final double[] ZOOMS = {4, 6, 8, 10};
    private static final double[] CAMERA_ZOOMS = {4, 8};
    /** What the sights of a launcher can be set to, in blocks. */
    private static final double[] RANGES = {50, 100, 150, 200};
    /** How far a scope wanders for somebody standing, in degrees. */
    private static final double WANDERS = 0.17;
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

    /** What it fires, or null for one that {@link #jams()}. */
    public ShellKind round() {
        return round;
    }

    /** Whether a thermal camera can be clipped on in front of its scope. */
    public boolean takesThermalOptics() {
        return hasScope();
    }

    /** The other kind of round there is for it, or null. */
    public ShellKind piercingRound() {
        return this == MARKSMAN_RIFLE ? ShellKind.PIERCING_ROUND : null;
    }

    /** Whether its owner can choose what to load it with. */
    public boolean hasTwoRounds() {
        return piercingRound() != null;
    }

    /** What it fires, for one that {@link #hasTwoRounds()} by what is in it. */
    public ShellKind round(boolean piercing) {
        return piercing && hasTwoRounds() ? piercingRound() : round;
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
        return !jams() && between != Math.rint(between);
    }

    /** Whether its owner can choose between single shots and automatic fire, or how a missile comes at its target. */
    public boolean hasChoice() {
        return fire == Fire.EITHER || this == JAVELIN;
    }

    /**
     * Whether it goes on firing while the trigger is held.
     *
     * @param chosen what its owner has set it to, if they can
     */
    public boolean goesOn(boolean chosen) {
        return fire == Fire.AUTOMATIC || (fire == Fire.EITHER && chosen);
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
            case LYING -> (crouched + rested) / 2;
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

    /** Whether its owner looks through a scope, not at a red dot. */
    public boolean hasScope() {
        return this == MARKSMAN_RIFLE;
    }

    /** Whether it has a thermal eyepiece camera (Javelin CLU). */
    public boolean hasThermalCamera() {
        return this == JAVELIN;
    }

    /** Whether the eye is right behind it while aiming and sees nothing else. */
    public boolean fillsTheEye() {
        return hasScope() || hasThermalCamera();
    }

    /** Whether it fires a missile that has to know its target first. */
    public boolean locksOn() {
        return this == JAVELIN || this == STINGER;
    }

    /** Whether its seeker only locks onto airborne heat sources (aircraft, drones, missiles). */
    public boolean huntsAir() {
        return this == STINGER;
    }

    /** Whether it fires nothing and disturbs radio links instead. */
    public boolean jams() {
        return this == DRONE_JAMMER;
    }

    /** Whether it is a tube on the shoulder. It is fired only from there, and something comes out behind too. */
    public boolean isLauncher() {
        return isThrownAway() || locksOn();
    }

    /** Whether nothing can be put in again, so that it is thrown away after its shot. */
    public boolean isThrownAway() {
        return this == ANTI_TANK_LAUNCHER;
    }

    /** How many settings its sight has: how much a scope magnifies, or how far away the target is. */
    public int settings() {
        return hasScope() ? ZOOMS.length : hasThermalCamera() ? CAMERA_ZOOMS.length : isThrownAway() ? RANGES.length : 1;
    }

    /** What its sight is set to at first. */
    public int firstSetting() {
        return 0;
    }

    /** For which distance the sight is set, in blocks. */
    public double range(int setting) {
        return hasScope() ? SCOPE_ZERO : isThrownAway() ? RANGES[Math.clamp(setting, 0, RANGES.length - 1)] : ZERO;
    }

    /** How much larger things look at one of these settings. */
    public double zoom(int setting) {
        double[] zooms = hasThermalCamera() ? CAMERA_ZOOMS : ZOOMS;
        return fillsTheEye() ? zooms[Math.clamp(setting, 0, zooms.length - 1)] : magnification;
    }

    /** How far what it points at wanders to either side, in degrees. Too little to notice with a red dot. */
    public double wanders(Support support) {
        return hasScope() ? WANDERS * unsteady(support) : 0;
    }

    /**
     * How far below the cross of the scope the mark for a distance is, in radians.
     *
     * @param distance in blocks
     */
    public double holdOver(double distance) {
        return round.raiseFor(distance, 0) - round.raiseFor(SCOPE_ZERO, 0);
    }

    /** How much larger things look through its sight, at the least. */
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
    public double raise(int setting) {
        return locksOn() || jams() ? 0 : Math.toDegrees(round.raiseFor(range(setting), 0));
    }
}
