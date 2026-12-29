package com.conasg.modernwarfare.core.gun;

import java.util.EnumMap;
import java.util.Map;

/**
 * How a gun and the hands on it move while they are being handled, as their owner sees it. A pose of the gun is how far it is
 * moved to the right, up and back, in blocks, and how far it is turned: nose up, nose to the left, and top to the left, in
 * degrees. A place of a hand is on the gun: right, up and back from the trigger.
 *
 * <p>Times of a reload are shares of the short one, as in {@link ReloadStep}. All others are seconds.
 */
public final class GunMotion {

    private static final double[] GRIP = {0.004, -0.052, 0.052};
    /** From this share of its reload on a launcher's new tube is in the hand. */
    private static final double FETCHED = 0.36;
    private static final Map<GunKind, GunMotion> ALL = new EnumMap<>(Map.of(
            GunKind.ASSAULT_RIFLE, rifle(GunKind.ASSAULT_RIFLE, new double[] {-0.012, -0.034, -0.300}, new double[] {-0.006, -0.130, -0.105}, 1),
            GunKind.MARKSMAN_RIFLE, rifle(GunKind.MARKSMAN_RIFLE, new double[] {-0.012, -0.012, -0.330}, new double[] {-0.006, -0.112, -0.100}, 1.25), GunKind.LIGHT_MACHINE_GUN, machineGun(),
            GunKind.ANTI_TANK_LAUNCHER, launcher(), GunKind.JAVELIN, javelin(), GunKind.STINGER, stinger(),
            GunKind.DRONE_JAMMER, rifle(GunKind.DRONE_JAMMER, new double[] {-0.012, -0.030, -0.270}, new double[] {-0.006, -0.100, -0.115}, 1.2)));

    /** A launcher's tube, from upright on the back to level. */
    private static final Track TUBE_TIPS = new Track(new double[] {FETCHED, 72}, new double[] {0.42, 68}, new double[] {0.54, 28},
            new double[] {0.62, 3}, new double[] {0.66, 0}, new double[] {0.72, 0});

    private final boolean overShoulder;
    private final double out;
    private final double in;
    private final double[] front;
    private final double[] magazine;
    private final Track reload;
    private final Track reloadEmpty;
    private final Track hand;
    private final Track handEmpty;
    private final Track grip;
    private final Track cover;
    private final Track draw;
    private final Track inspect;

    private GunMotion(GunKind kind, double[] front, double[] magazine, Track[] gun, Track[] hand, Track grip, Track cover, Track draw, Track inspect) {
        overShoulder = kind.locksOn();
        out = kind.locksOn() ? FETCHED : ReloadStep.OUT.share(kind);
        in = ReloadStep.IN.share(kind);
        this.front = front;
        this.magazine = magazine;
        reload = gun[0];
        reloadEmpty = gun[1];
        this.hand = hand[0];
        handEmpty = hand[1];
        this.grip = grip;
        this.cover = cover;
        this.draw = draw;
        this.inspect = inspect;
    }

    public static GunMotion of(GunKind kind) {
        return ALL.get(kind);
    }

    private static double emptyEnd(GunKind kind) {
        return kind.reloadTicks(true) / (double) kind.reloadTicks(false);
    }

    /** @param slow how much longer it takes to bring up than a short rifle */
    private static GunMotion rifle(GunKind kind, double[] front, double[] magazine, double slow) {
        double out = ReloadStep.OUT.share(kind);
        double in = ReloadStep.IN.share(kind);
        double bolt = ReloadStep.BOLT.share(kind);
        double end = emptyEnd(kind);
        double[] boltCatch = {-0.036, 0.006, -0.036}; // on the left. It lets the bolt go forward
        // The gun answers whatever the hand does to it: it dips as the magazine is torn out and jumps as the new one goes home
        double[][] change = {
                {0, 0, 0, 0, 0, 0, 0},
                {0.13, -0.070, 0.105, -0.030, 18, 4, -27},
                {out - 0.01, -0.072, 0.112, -0.030, 20, 4, -30},
                {out + 0.05, -0.066, 0.086, -0.026, 12, 2, -23},
                {0.36, -0.074, 0.112, -0.030, 21, 5, -31},
                {0.56, -0.070, 0.106, -0.028, 19, 4, -28},
                {in - 0.03, -0.068, 0.098, -0.028, 16, 3, -27},
                {in + 0.03, -0.062, 0.132, -0.024, 23, 3, -21},
                {in + 0.12, -0.060, 0.092, -0.026, 14, 3, -20}};
        double[][] swap = {
                hand(0, front, 0, 0, 0),
                hand(out - 0.06, magazine, 0, 0, 0),
                hand(out, magazine, 0, 0, 0),
                hand(out + 0.05, magazine, -0.010, -0.075, 0.015),
                hand(0.37, magazine, -0.110, -0.460, 0.130),
                hand(0.46, magazine, -0.110, -0.460, 0.130),
                hand(in - 0.10, magazine, -0.020, -0.105, 0.020),
                hand(in - 0.05, magazine, -0.004, -0.060, 0.004),
                hand(in, magazine, 0, 0, 0),
                hand(in + 0.06, magazine, 0, 0, 0)};
        Track[] gun = {
                new Track(join(change, new double[][] {{1, 0, 0, 0, 0, 0, 0}})),
                new Track(join(change, new double[][] {
                        {bolt - 0.09, -0.050, 0.078, -0.020, 11, -2, -17},
                        {bolt - 0.01, -0.044, 0.080, -0.016, 11, -4, -19},
                        {bolt + 0.04, -0.040, 0.064, -0.052, 6, -1, -12},
                        {end, 0, 0, 0, 0, 0, 0}}))};
        Track[] hand = {
                new Track(join(swap, new double[][] {hand(1, front, 0, 0, 0)})),
                new Track(join(swap, new double[][] {
                        hand(bolt - 0.09, boltCatch, -0.045, -0.008, 0.010),
                        hand(bolt, boltCatch, 0, 0, 0),
                        hand(bolt + 0.05, boltCatch, 0.004, 0, 0),
                        hand(end, front, 0, 0, 0)}))};
        // Brought up from below, a touch too far, and settled
        Track draw = new Track(new double[][] {
                {0, 0.070, -0.420, 0.120, -34, 16, 26},
                {0.24 * slow, 0.010, -0.050, 0.030, -4, 5, 9},
                {0.38 * slow, -0.006, 0.016, -0.008, 3.5, -1.5, -3},
                {0.58 * slow, 0, 0, 0, 0, 0, 0}});
        // Turned over to look at one side and then the other
        Track inspect = new Track(new double[][] {
                {0, 0, 0, 0, 0, 0, 0},
                {0.50, -0.110, 0.085, -0.090, 13, 46, -10},
                {0.75, -0.115, 0.080, -0.095, 11, 50, -15},
                {1.80, -0.105, 0.086, -0.090, 14, 54, -19},
                {2.35, -0.110, 0.100, -0.110, 36, 6, 20},
                {2.65, -0.130, 0.085, -0.130, 46, -6, 40},
                {3.60, -0.135, 0.090, -0.130, 49, -10, 46},
                {4.05, -0.010, 0.020, -0.010, 4, 2, 6},
                {4.35, 0, 0, 0, 0, 0, 0}});
        return new GunMotion(kind, front, magazine, gun, hand, still(GRIP), still(new double[] {0}), draw, inspect);
    }

    /** Heavier, so everything takes longer and swings less. The left hand does all of the reload but the last pull. */
    private static GunMotion machineGun() {
        GunKind kind = GunKind.LIGHT_MACHINE_GUN;
        double open = ReloadStep.OPEN.share(kind);
        double out = ReloadStep.OUT.share(kind);
        double in = ReloadStep.IN.share(kind);
        double close = ReloadStep.CLOSE.share(kind);
        double bolt = ReloadStep.BOLT.share(kind);
        double end = emptyEnd(kind);
        double[] front = {-0.006, -0.022, -0.305};
        double[] box = {-0.062, -0.085, -0.100};
        double[] latch = {-0.004, 0.112, -0.006};
        double[] lifted = {-0.012, 0.245, -0.165}; // the same edge of the cover, once that stands open
        double[] tray = {-0.040, 0.092, -0.085};
        double[] handle = {0.036, 0.048, -0.150}; // of the bolt, on the right
        double[][] change = {
                {0, 0, 0, 0, 0, 0, 0},
                {open - 0.03, -0.080, 0.055, -0.080, 8, 14, -14},
                {open, -0.080, 0.052, -0.080, 7, 14, -14},
                {open + 0.04, -0.080, 0.078, -0.080, 12, 13, -13},
                {out - 0.02, -0.085, 0.120, -0.085, 16, 12, -26},
                {out + 0.03, -0.080, 0.134, -0.085, 18, 11, -22},
                {0.45, -0.085, 0.120, -0.085, 16, 13, -27},
                {in - 0.03, -0.082, 0.108, -0.085, 14, 12, -25},
                {in + 0.02, -0.078, 0.132, -0.085, 18, 11, -20},
                {in + 0.10, -0.080, 0.066, -0.080, 8, 14, -14},
                {close - 0.03, -0.080, 0.070, -0.080, 9, 14, -13},
                {close + 0.02, -0.078, 0.038, -0.080, 3, 13, -12}};
        double[][] swap = {
                hand(0, front, 0, 0, 0),
                hand(open - 0.03, latch, 0, 0, 0),
                hand(open, latch, 0, 0, 0),
                hand(open + 0.05, lifted, 0, 0, 0),
                hand(out - 0.05, box, 0, 0, 0),
                hand(out, box, 0, 0, 0),
                hand(out + 0.05, box, -0.050, -0.090, 0.020),
                hand(0.40, box, -0.130, -0.480, 0.130),
                hand(0.47, box, -0.130, -0.480, 0.130),
                hand(in - 0.06, box, -0.030, -0.100, 0.015),
                hand(in, box, 0, 0, 0),
                hand(in + 0.03, box, 0, 0, 0),
                hand(in + 0.09, tray, -0.020, -0.010, 0),
                hand(in + 0.14, tray, 0.034, 0.006, 0), // the belt is laid in
                hand(close - 0.045, lifted, 0, 0, 0),
                hand(close, latch, 0, 0.004, -0.020),
                hand(close + 0.04, latch, 0, 0, -0.020)};
        Track[] gun = {
                new Track(join(change, new double[][] {{1, 0, 0, 0, 0, 0, 0}})),
                new Track(join(change, new double[][] {
                        {bolt - 0.08, -0.050, 0.050, -0.060, 6, 6, 4},
                        {bolt - 0.04, -0.050, 0.052, -0.066, 7, 5, 8},
                        {bolt, -0.048, 0.056, -0.030, 9, 4, 9},
                        {bolt + 0.05, -0.040, 0.040, -0.050, 4, 3, 4},
                        {end, 0, 0, 0, 0, 0, 0}}))};
        Track[] hand = {
                new Track(join(swap, new double[][] {hand(1, front, 0, 0, 0)})),
                new Track(join(swap, new double[][] {hand(bolt - 0.05, front, 0, 0, 0), hand(end, front, 0, 0, 0)}))};
        Track grip = new Track(new double[][] {
                hand(0, GRIP, 0, 0, 0),
                hand(bolt - 0.14, GRIP, 0, 0, 0),
                hand(bolt - 0.05, handle, 0, 0, 0),
                hand(bolt, handle, 0, 0, 0.110),
                hand(bolt + 0.02, handle, 0, 0, 0.110),
                hand(end, GRIP, 0, 0, 0)});
        Track cover = new Track(new double[][] {
                {0, 0}, {open, 0}, {open + 0.05, 102}, {close - 0.045, 102}, {close, 0}, {end, 0}});
        Track draw = new Track(new double[][] {
                {0, 0.080, -0.480, 0.140, -30, 14, 20},
                {0.42, 0.014, -0.060, 0.030, -5, 5, 8},
                {0.62, -0.005, 0.014, -0.006, 2.5, -1, -2},
                {0.90, 0, 0, 0, 0, 0, 0}});
        Track inspect = new Track(new double[][] {
                {0, 0, 0, 0, 0, 0, 0},
                {0.65, -0.120, 0.085, -0.150, 11, 44, -10},
                {0.95, -0.125, 0.080, -0.155, 9, 47, -14},
                {2.10, -0.115, 0.086, -0.150, 12, 50, -17},
                {2.75, -0.120, 0.095, -0.160, 32, 6, 18},
                {3.10, -0.140, 0.080, -0.180, 40, -5, 34},
                {4.10, -0.145, 0.085, -0.180, 43, -8, 39},
                {4.65, -0.010, 0.020, -0.010, 4, 2, 6},
                {5.00, 0, 0, 0, 0, 0, 0}});
        return new GunMotion(kind, front, box, gun, hand, grip, cover, draw, inspect);
    }

    /** Swung up onto the shoulder. There is nothing to reload, so during one it would lie still. */
    private static GunMotion launcher() {
        double[] front = {-0.012, 0.058, -0.270};
        double[] grip = {0.012, 0.056, 0.030};
        Track gun = still(new double[6]);
        Track hand = still(front);
        Track draw = new Track(new double[][] {
                {0, 0.120, -0.560, 0.160, -38, 24, 34},
                {0.42, 0.030, -0.090, 0.050, -9, 8, 14},
                {0.68, -0.008, 0.022, -0.010, 3, -1.5, -3},
                {0.95, 0, 0, 0, 0, 0, 0}});
        Track inspect = new Track(new double[][] {
                {0, 0, 0, 0, 0, 0, 0},
                {0.65, -0.120, 0.060, -0.200, 10, 40, -12},
                {2.00, -0.115, 0.066, -0.200, 13, 46, -18},
                {2.75, -0.120, 0.070, -0.210, 24, 8, 16},
                {3.90, -0.130, 0.066, -0.215, 28, 2, 24},
                {4.50, -0.010, 0.020, -0.010, 4, 2, 6},
                {4.85, 0, 0, 0, 0, 0, 0}});
        return new GunMotion(GunKind.ANTI_TANK_LAUNCHER, front, front, new Track[] {gun, gun}, new Track[] {hand, hand}, still(grip), still(new double[] {0}),
                draw, inspect);
    }

    /**
     * The sight stays in the right hand. The left one takes a new tube off the back, brings it over the shoulder and lays it
     * against the sight from the right. From below it would have to pass through the right arm.
     */
    private static GunMotion javelin() {
        double in = ReloadStep.IN.share(GunKind.JAVELIN);
        double[] front = {-0.140, -0.040, 0.006};
        double[] grip = {0, -0.040, 0.012};
        double[] tube = {0.095, 0.046, -0.240};
        Track gun = new Track(new double[][] {
                {0, 0, 0, 0, 0, 0, 0},
                {0.18, -0.060, 0.010, -0.030, 2, 3, 6},
                {in - 0.12, -0.066, 0.014, -0.030, 3, 4, 7},
                {in, -0.050, 0.010, -0.020, 2, 2, 4},
                {in + 0.07, -0.062, 0.022, -0.026, 4, 4, 2},
                {1, 0, 0, 0, 0, 0, 0}});
        Track hand = new Track(new double[][] {
                hand(0, front, 0, 0, 0),
                hand(0.30, tube, 0.250, -0.150, 0.900),
                hand(0.38, tube, 0.250, -0.150, 0.900),
                hand(0.52, tube, 0.220, 0.140, 0.450),
                hand(in - 0.10, tube, 0.090, 0.040, 0.060),
                hand(in - 0.04, tube, 0.030, 0.006, 0),
                hand(in, tube, 0, 0, 0),
                hand(in + 0.08, tube, 0, 0, 0),
                hand(1, front, 0, 0, 0)});
        Track draw = new Track(new double[][] {
                {0, 0.120, -0.560, 0.160, -34, 20, 28},
                {0.46, 0.028, -0.080, 0.045, -8, 7, 12},
                {0.74, -0.007, 0.020, -0.010, 3, -1.5, -3},
                {1.05, 0, 0, 0, 0, 0, 0}});
        Track inspect = new Track(new double[][] {
                {0, 0, 0, 0, 0, 0, 0},
                {0.70, -0.110, 0.060, -0.200, 9, 38, -10},
                {2.10, -0.105, 0.066, -0.200, 12, 44, -15},
                {2.85, -0.110, 0.070, -0.210, 20, -14, 12},
                {4.10, -0.120, 0.066, -0.215, 24, -20, 18},
                {4.70, -0.010, 0.020, -0.010, 4, -2, 5},
                {5.05, 0, 0, 0, 0, 0, 0}});
        return new GunMotion(GunKind.JAVELIN, front, tube, new Track[] {gun, gun}, new Track[] {hand, hand}, still(grip), still(new double[] {0}), draw, inspect);
    }

    /**
     * The gripstock stays in the right hand. The left one takes a new tube off the back, brings it over the shoulder and
     * lowers it onto the gripstock, over the antenna on its right.
     */
    private static GunMotion stinger() {
        double in = ReloadStep.IN.share(GunKind.STINGER);
        double[] front = {-0.004, -0.024, -0.165}; // under the gripstock, behind the coolant bottle
        double[] grip = {0.0, -0.042, 0.015};
        double[] tube = {0.0, 0.014, -0.440}; // from below, in front of the gripstock
        Track gun = new Track(new double[][] {
                {0, 0, 0, 0, 0, 0, 0},
                {0.18, -0.055, 0.010, -0.030, 2, 4, 5},
                {in - 0.12, -0.060, 0.012, -0.030, 2, 5, 6},
                {in, -0.045, -0.004, -0.020, 0, 2, 3},
                {in + 0.07, -0.050, 0.016, -0.024, 3, 2, 2},
                {1, 0, 0, 0, 0, 0, 0}});
        Track hand = new Track(new double[][] {
                hand(0, front, 0, 0, 0),
                hand(0.30, tube, 0.250, -0.100, 0.900),
                hand(0.38, tube, 0.250, -0.100, 0.900),
                hand(0.52, tube, 0.220, 0.200, 0.450),
                hand(in - 0.12, tube, 0.080, 0.170, 0.060),
                hand(in - 0.07, tube, 0, 0.120, 0),
                hand(in, tube, 0, 0, 0),
                hand(in + 0.08, tube, 0, 0, 0),
                hand(1, front, 0, 0, 0)});
        Track draw = new Track(new double[][] {
                {0, 0.115, -0.540, 0.150, -35, 22, 30},
                {0.44, 0.025, -0.080, 0.045, -8, 7, 12},
                {0.70, -0.007, 0.020, -0.010, 3, -1.5, -3},
                {0.98, 0, 0, 0, 0, 0, 0}});
        Track inspect = new Track(new double[][] {
                {0, 0, 0, 0, 0, 0, 0},
                {0.65, -0.110, 0.055, -0.190, 9, 38, -10},
                {2.00, -0.105, 0.062, -0.190, 12, 44, -15},
                {2.75, -0.110, 0.066, -0.200, 22, -12, 12},
                {3.95, -0.120, 0.062, -0.205, 26, -18, 18},
                {4.55, -0.010, 0.020, -0.010, 4, -2, 5},
                {4.90, 0, 0, 0, 0, 0, 0}});
        return new GunMotion(GunKind.STINGER, front, tube, new Track[] {gun, gun}, new Track[] {hand, hand}, still(grip), still(new double[] {0}), draw, inspect);
    }

    /** Whether there is a tube against the sight, or in the hand on its way there. */
    public boolean isMagazineThere(double share) {
        return share > out;
    }

    /**
     * How far the magazine or tube is from its place in the gun: to the right, up and back, and how many degrees its front
     * end is tipped up.
     */
    public double[] carried(double share, boolean empty) {
        if (!isMagazineInHand(share)) {
            return new double[4];
        }
        double[] at = hand(share, empty);
        double up = at[1] - magazine[1];
        // A magazine tips over as it goes down. A tube hangs upright on the back
        return new double[] {at[0] - magazine[0], up, at[2] - magazine[2], overShoulder ? TUBE_TIPS.at(share)[0] : 55 * up};
    }

    private static Track still(double[] at) {
        double[] row = new double[at.length + 1];
        System.arraycopy(at, 0, row, 1, at.length);
        double[] later = row.clone();
        later[0] = 1;
        return new Track(row, later);
    }

    private static double[] hand(double time, double[] at, double right, double up, double back) {
        return new double[] {time, at[0] + right, at[1] + up, at[2] + back};
    }

    private static double[][] join(double[][] first, double[][] then) {
        double[][] all = java.util.Arrays.copyOf(first, first.length + then.length);
        System.arraycopy(then, 0, all, first.length, then.length);
        return all;
    }

    /** Where the front hand holds the gun. */
    public double[] front() {
        return front.clone();
    }

    /** Where the front hand holds the magazine or the box while that is on the gun. */
    public double[] magazine() {
        return magazine.clone();
    }

    /** The gun during a reload. */
    public double[] reload(double share, boolean empty) {
        return (empty ? reloadEmpty : reload).at(share);
    }

    /** The front hand during a reload. */
    public double[] hand(double share, boolean empty) {
        return (empty ? handEmpty : hand).at(share);
    }

    /** The hand at the trigger, which lets go only to pull the bolt back. */
    public double[] grip(double share, boolean empty) {
        return grip.at(empty ? share : 0);
    }

    /** How far the cover over the belt stands open, in degrees. */
    public double cover(double share) {
        return cover.at(share)[0];
    }

    /** Taking it in hand. */
    public Track draw() {
        return draw;
    }

    /** Looking it over. */
    public Track inspect() {
        return inspect;
    }

    /** Whether the magazine is in the hand and not in the gun. */
    public boolean isMagazineInHand(double share) {
        return share > out && share < in;
    }
}
