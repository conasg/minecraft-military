package com.conasg.modernwarfare.core.vehicle;

/** What turrets and aircraft fire. Real ones fly two or three times as fast, too quick to see over a view this short. */
public enum ShellKind {
    /** A dense dart. Goes through walls and armour, and only hurts what it hits. */
    ARMOUR_PIERCING(500, 70, 75, 100, 2.5, 0.5, 0, 25, 0, 0.01, 0),
    /** Bursts on the first thing it meets, and wears walls down. */
    EXPLOSIVE(400, 24, 12, 100, 0, 1, 3.5, 25, 0, 0.01, 0),
    /** From the machine gun beside the cannon. Goes through a plank or a car door, but only rattles on armour. */
    BULLET(500, 8, 8, 9, 1.2, 0.05, 0, 200, 0, 0, 0),
    /** The jet from a missile's warhead, which goes through any armour there is. {@link TowFlight} moves the missile itself. */
    MISSILE(110, 700, 800, 200, 7, 40, 0, 1, 70, 1, 0),
    /** A tank's long dart. Goes through a house, and any side of a tank but the front. */
    SABOT(800, 900, 480, 400, 12.1, 4, 0, 1, 0, 0.25, 24000),
    /** A tank's other round: a jet that goes through armour, inside a charge that brings down walls. */
    HEAT(550, 750, 430, 400, 5, 40, 0, 1, 30, 0.25, 26000),
    /** A 155 mm howitzer shell: ten kilograms of explosive, and splinters that go through thin steel. */
    HOWITZER(350, 220, 60, 400, 1.2, 60, 0, 1, 150, 0.4, 42000),
    /** From the gun under a helicopter's nose: bursts like {@link #EXPLOSIVE}, and goes through thin armour. */
    CHAIN_GUN(420, 26, 38, 100, 0, 1, 4, 50, 0, 0.01, 0),
    /** A 70 mm rocket that flies where it was pointed. */
    ROCKET(240, 170, 60, 300, 1.2, 10, 0, 7, 9, 0.4, 0),
    /** A missile that finds its own way. {@link HunterFlight} moves it, and its warhead is that of {@link #MISSILE}. */
    HUNTER(HunterFlight.FASTEST, 700, 800, 200, 7, 40, 0, 1, 70, 1, 0),
    /** A plane's missile against other aircraft: the rocket that the anti-air batteries fire, let go in flight. */
    SEEKER(105, 0, 0, 0, 0, 0, 0, 1, 20, 1, 0),
    /** A missile that flies to a radar by its own beam. {@link HunterFlight} moves it. */
    HARM(HunterFlight.FASTEST, 0, 0, 0, 0, 0, 0, 1, 130, 1.5, 0),
    /** A cruise missile dropped from a plane, with whatever warhead it was given. */
    CRUISE(80, 0, 0, 0, 0, 0, 0, 1, 0, 3, 0),
    /** A bomb that only falls. {@link com.conasg.modernwarfare.core.flight.BombFall} moves it. */
    BOMB(0, 0, 0, 0, 0, 0, 0, 1, 0, 2, 0),
    /** From the fixed gun of a fighter: like {@link #CHAIN_GUN}, but twice as many in the same time. */
    FIGHTER_GUN(500, 28, 34, 100, 0, 1, 4, 60, 0, 0.01, 0),
    /** A small bomb that glides to where a drone's camera points. {@link com.conasg.modernwarfare.core.strike.GuidedBomb} moves it. */
    GUIDED_BOMB(0, 420, 260, 200, 3, 20, 0, 1, 26, 0.8, 0),
    /** 5.56 mm, from a gun that somebody carries: {@link com.conasg.modernwarfare.core.gun.GunKind}. */
    RIFLE_ROUND(600, 4, 6, 7, 1.0, 0.03, 0, 30, 0, 0, 0),
    /** 7.62 mm for a marksman: heavier and a little slower, so it hits harder and drops more. */
    MARKSMAN_ROUND(520, 8, 10, 12, 2.0, 0.08, 0, 20, 0, 0, 0),
    /** From a launcher on somebody's shoulder: a jet like that of {@link #HEAT}, with a smaller charge around it. */
    ANTI_TANK_ROCKET(150, 480, 400, 400, 4, 12, 0, 1, 14, 0.3, 0),
    /** From somebody's shoulder too, but it finds its own way like {@link #HUNTER} and comes down from above. */
    JAVELIN(HunterFlight.Profile.SHOULDER.fastest(), 700, 800, 200, 7, 40, 0, 1, 70, 1, 0),
    /** A shoulder-launched heat-seeking missile against aircraft and drones. */
    STINGER(116, 0, 0, 0, 0, 0, 0, 1, 18, 1, 0),
    /** 35 mm from an anti-aircraft gun: bursts like {@link #EXPLOSIVE}, and leaves the barrel faster than anything its size. */
    FLAK(560, 26, 30, 100, 0, 1.3, 4.5, 80, 0, 0.01, 0),
    /** Its dart, for whatever drives up to it on the ground. */
    FLAK_PIERCING(600, 75, 90, 100, 2.8, 0.7, 0, 20, 0, 0.01, 0),
    /** The howitzer's other shell. A small charge bursts it open, and burning magnesium and thermite come out. */
    THERMITE(350, 120, 30, 400, 0.8, 15, 0, 1, 30, 0.4, 42000),
    /**
     * 7.62 mm with a hard core. No plate or helmet stops it, but it makes a smaller wound. Hard on a lorry's engine, though not
     * strong enough for the thinnest roof of an armoured vehicle. As fast as {@link #MARKSMAN_ROUND}, or the marks of the scope
     * would be wrong for one of them.
     */
    PIERCING_ROUND(520, 16, 14, 9, 2.0, 0.08, 0, 20, 0, 0, 0),
    /** The howitzer's shell full of small anti-tank mines. Only a small charge opens it. */
    MINES(350, 120, 30, 400, 0.8, 8, 0, 1, 4, 0.3, 42000),
    /** The howitzer's smoke shell: {@link com.conasg.modernwarfare.core.warhead.SmokeWarhead}. */
    SMOKE(350, 120, 30, 400, 0.8, 8, 0, 1, 2, 0.1, 42000),
    /** The howitzer's shell with a flare in it. */
    ILLUMINATION(350, 120, 30, 400, 0.8, 8, 0, 1, 2, 0.2, 42000);

    /** Blocks per second, each second. */
    public static final double GRAVITY = 9.81;
    /** What the splash does to someone right beside it. */
    private static final double SPLASH = 26;

    private final double speed;
    private final double onVehicles;
    private final double pierces;
    private final double onBodies;
    private final double punch;
    private final double wear;
    private final double reach;
    private final int inBox;
    private final double megajoules;
    private final double cooksOff;
    private final double recoil;

    ShellKind(double speed, double onVehicles, double pierces, double onBodies, double punch, double wear, double reach, int inBox,
              double megajoules, double cooksOff, double recoil) {
        this.speed = speed;
        this.onVehicles = onVehicles;
        this.pierces = pierces;
        this.onBodies = onBodies;
        this.punch = punch;
        this.wear = wear;
        this.reach = reach;
        this.inBox = inBox;
        this.megajoules = megajoules;
        this.cooksOff = cooksOff;
        this.recoil = recoil;
    }

    /** Blocks per second. */
    public double speed() {
        return speed;
    }

    public double onVehicles() {
        return onVehicles;
    }

    /** How much steel it goes through, struck square on, in millimetres. */
    public double pierces() {
        return pierces;
    }

    /** Whether it is made to stop tanks: a jet or a long dart. */
    public boolean stopsTanks() {
        return pierces >= 400;
    }

    /** Any shell kills whoever it strikes, whatever they wear. */
    public double onBodies() {
        return onBodies;
    }

    /** How much wall it can go through: see {@link Wall#thickness}. */
    public double punch() {
        return punch;
    }

    /** How much it does to a block it strikes: see {@link Wall#toughness}. */
    public double wear() {
        return wear;
    }

    /** How far its splinters fly, or 0 if it does not burst. */
    public double reach() {
        return reach;
    }

    /** How many come in a box. */
    public int inBox() {
        return inBox;
    }

    /** The size of its explosion, or 0 if it has none to speak of. */
    public double megajoules() {
        return megajoules;
    }

    /** Whether it goes off with a real explosion, behind a jet that goes through armour. */
    public boolean blasts() {
        return megajoules > 0;
    }

    /** What one of them adds to the explosion of a vehicle that burns out, counted in rockets. */
    public double cooksOff() {
        return cooksOff;
    }

    /** How hard firing one shoves the vehicle, in kilogram blocks per second. 0 if nobody would notice. */
    public double recoil() {
        return recoil;
    }

    /** Whether it flies by itself as a missile, rather than with the other shells. */
    public boolean isMissile() {
        return this == MISSILE || this == HUNTER || this == JAVELIN || this == STINGER || isDropped();
    }

    /** Whether it only hangs under a plane. These fly as entities of their own and do their harm in their own way. */
    public boolean isDropped() {
        return this == SEEKER || this == HARM || this == CRUISE || this == BOMB || this == GUIDED_BOMB;
    }

    /** Whether a howitzer fires it. */
    public boolean isHowitzer() {
        return this == HOWITZER || filling() != Filling.EXPLOSIVE;
    }

    /** What is in a howitzer's shell. */
    public Filling filling() {
        return switch (this) {
            case THERMITE -> Filling.INCENDIARY;
            case MINES -> Filling.MINES;
            case SMOKE -> Filling.SMOKE;
            case ILLUMINATION -> Filling.ILLUMINATION;
            default -> Filling.EXPLOSIVE;
        };
    }

    /** Whether it is only a bullet, which does nothing to a vehicle as a whole. */
    public boolean isBullet() {
        return this == BULLET || isHandheld();
    }

    /** Whether it comes from a gun in somebody's hands. */
    public boolean isHandheld() {
        return this == RIFLE_ROUND || this == MARKSMAN_ROUND || this == PIERCING_ROUND;
    }

    /** Whether it is a bullet that no armour for people stops. */
    public boolean defeatsPlates() {
        return this == PIERCING_ROUND;
    }

    /** How far it has to fly before its charge can go off. */
    public double armed() {
        return 0;
    }

    /** Whether it bursts into splinters. */
    public boolean bursts() {
        return reach > 0;
    }

    /** What its splinters do to someone this far away in the open. */
    public double splash(double distance) {
        return distance >= reach ? 0 : SPLASH * (1 - distance / reach);
    }

    /**
     * How steeply to fire to hit something, in radians above level.
     *
     * @param across how far away it is over the ground
     * @param up     how much higher it is
     */
    public double raiseFor(double across, double up) {
        if (across < 1e-6) {
            return up >= 0 ? Math.PI / 2 : -Math.PI / 2;
        }
        double v2 = speed * speed;
        double root = v2 * v2 - GRAVITY * (GRAVITY * across * across + 2 * up * v2);
        return Math.atan2(v2 - Math.sqrt(Math.max(0, root)), GRAVITY * across);
    }

    /** How far it has fallen below its line after flying this far. */
    public double drop(double distance) {
        double t = distance / speed;
        return GRAVITY * t * t / 2;
    }
}
