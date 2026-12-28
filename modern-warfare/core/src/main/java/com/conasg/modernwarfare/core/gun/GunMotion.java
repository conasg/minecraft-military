package com.conasg.modernwarfare.core.gun;

/**
 * How a rifle and the hand in front move while they are being handled, as their owner sees it. A pose of the gun is how
 * far it is moved to the right, up and back, in blocks, and how far it is turned: nose up, nose to the left, and top to
 * the left, in degrees. A place of the hand is on the gun: right, up and back from the trigger.
 *
 * <p>Times of a reload are shares of the short one, as in {@link ReloadStep}. All others are seconds.
 */
public final class GunMotion {

    /** Where the front hand holds the gun, and where it holds the magazine. */
    private static final double[] FRONT = {-0.012, -0.034, -0.300};
    private static final double[] MAGAZINE = {-0.006, -0.130, -0.105};
    /** The catch on the left that lets the bolt go forward. */
    private static final double[] CATCH = {-0.036, 0.006, -0.036};

    private static final double OUT = ReloadStep.OUT.share();
    private static final double IN = ReloadStep.IN.share();
    private static final double BOLT = ReloadStep.BOLT.share();
    private static final double EMPTY_END = GunKind.ASSAULT_RIFLE.reloadTicks(true) / (double) GunKind.ASSAULT_RIFLE.reloadTicks(false);

    /** The gun answers whatever the hand does to it: it dips as the magazine is torn out and jumps as the new one goes home. */
    private static final double[][] CHANGE = {
            {0, 0, 0, 0, 0, 0, 0},
            {0.13, -0.070, 0.105, -0.030, 18, 4, -27},
            {OUT - 0.01, -0.072, 0.112, -0.030, 20, 4, -30},
            {OUT + 0.05, -0.066, 0.086, -0.026, 12, 2, -23},
            {0.36, -0.074, 0.112, -0.030, 21, 5, -31},
            {0.56, -0.070, 0.106, -0.028, 19, 4, -28},
            {IN - 0.03, -0.068, 0.098, -0.028, 16, 3, -27},
            {IN + 0.03, -0.062, 0.132, -0.024, 23, 3, -21},
            {IN + 0.12, -0.060, 0.092, -0.026, 14, 3, -20}};

    private static final Track RELOAD = new Track(join(CHANGE, new double[][] {
            {1, 0, 0, 0, 0, 0, 0}}));
    private static final Track RELOAD_EMPTY = new Track(join(CHANGE, new double[][] {
            {BOLT - 0.09, -0.050, 0.078, -0.020, 11, -2, -17},
            {BOLT - 0.01, -0.044, 0.080, -0.016, 11, -4, -19},
            {BOLT + 0.04, -0.040, 0.064, -0.052, 6, -1, -12},
            {EMPTY_END, 0, 0, 0, 0, 0, 0}}));

    private static final double[][] SWAP = {
            hand(0, FRONT, 0, 0, 0),
            hand(OUT - 0.06, MAGAZINE, 0, 0, 0),
            hand(OUT, MAGAZINE, 0, 0, 0),
            hand(OUT + 0.05, MAGAZINE, -0.010, -0.075, 0.015),
            hand(0.37, MAGAZINE, -0.110, -0.460, 0.130),
            hand(0.46, MAGAZINE, -0.110, -0.460, 0.130),
            hand(IN - 0.10, MAGAZINE, -0.020, -0.105, 0.020),
            hand(IN - 0.05, MAGAZINE, -0.004, -0.060, 0.004),
            hand(IN, MAGAZINE, 0, 0, 0),
            hand(IN + 0.06, MAGAZINE, 0, 0, 0)};

    private static final Track HAND = new Track(join(SWAP, new double[][] {
            hand(1, FRONT, 0, 0, 0)}));
    private static final Track HAND_EMPTY = new Track(join(SWAP, new double[][] {
            hand(BOLT - 0.09, CATCH, -0.045, -0.008, 0.010),
            hand(BOLT, CATCH, 0, 0, 0),
            hand(BOLT + 0.05, CATCH, 0.004, 0, 0),
            hand(EMPTY_END, FRONT, 0, 0, 0)}));

    /** Brought up from below, a touch too far, and settled. */
    public static final Track DRAW = new Track(new double[][] {
            {0, 0.070, -0.420, 0.120, -34, 16, 26},
            {0.24, 0.010, -0.050, 0.030, -4, 5, 9},
            {0.38, -0.006, 0.016, -0.008, 3.5, -1.5, -3},
            {0.58, 0, 0, 0, 0, 0, 0}});

    /** Turned over to look at one side and then the other. */
    public static final Track INSPECT = new Track(new double[][] {
            {0, 0, 0, 0, 0, 0, 0},
            {0.50, -0.110, 0.085, -0.090, 13, 46, -10},
            {0.75, -0.115, 0.080, -0.095, 11, 50, -15},
            {1.80, -0.105, 0.086, -0.090, 14, 54, -19},
            {2.35, -0.110, 0.100, -0.110, 36, 6, 20},
            {2.65, -0.130, 0.085, -0.130, 46, -6, 40},
            {3.60, -0.135, 0.090, -0.130, 49, -10, 46},
            {4.05, -0.010, 0.020, -0.010, 4, 2, 6},
            {4.35, 0, 0, 0, 0, 0, 0}});

    private GunMotion() {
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
    public static double[] front() {
        return FRONT.clone();
    }

    /** Where the front hand holds the magazine while that is in the gun. */
    public static double[] magazine() {
        return MAGAZINE.clone();
    }

    /** The gun during a reload. */
    public static double[] reload(double share, boolean empty) {
        return (empty ? RELOAD_EMPTY : RELOAD).at(share);
    }

    /** The front hand during a reload. */
    public static double[] hand(double share, boolean empty) {
        return (empty ? HAND_EMPTY : HAND).at(share);
    }

    /** Whether the magazine is in the hand and not in the gun. */
    public static boolean isMagazineInHand(double share) {
        return share > OUT && share < IN;
    }
}
