package com.conasg.modernwarfare.core.charge;

/**
 * A mine detector: a disc held close above the ground ahead, which feels the metal in a mine. The stronger it feels it, the faster
 * it beeps. How deep a mine is buried makes no difference.
 */
public final class MineDetector {

    /** How many blocks ahead of its owner's feet the disc is. */
    public static final double AHEAD = 1.5;
    /** A mine further above or below the disc than this is on other ground. */
    public static final double LEVEL = 1.0;
    public static final int LAMPS = 5;
    /** From here on the beeps are one steady tone. */
    private static final double STEADY = 0.9;
    private static final int SLOWEST = 16;
    private static final int FASTEST = 3;

    private int since = SLOWEST;

    /** How far beyond its edge a mine is felt. There is no metal in C4. */
    public static double reach(ChargeKind kind) {
        return switch (kind) {
            case ANTI_TANK_MINE -> 1.5;
            case SCATTERED_MINE -> 1.1;
            case ANTI_PERSONNEL_MINE, CLAYMORE -> 0.9;
            case C4 -> 0;
        };
    }

    /**
     * @param away from the middle of the disc to the middle of the mine, along the ground
     * @return from 0 for nothing to 1 for right above it
     */
    public static double signal(ChargeKind kind, double away) {
        double reach = reach(kind);
        return reach <= 0 ? 0 : Math.clamp(1 - Math.max(0, away - kind.radius()) / reach, 0.0, 1.0);
    }

    public static boolean isSteady(double signal) {
        return signal >= STEADY;
    }

    /** How many lamps on its handle shine. */
    public static int lamps(double signal) {
        return signal <= 0 ? 0 : isSteady(signal) ? LAMPS : 1 + (int) (signal / STEADY * (LAMPS - 1));
    }

    /** Ticks from one beep to the next: whole ones, or the beeps would limp. */
    static int pause(double signal) {
        return (int) Math.round(SLOWEST + (FASTEST - SLOWEST) * Math.clamp(signal / STEADY, 0.0, 1.0));
    }

    /** Once in each tick. @return whether it beeps in this one */
    public boolean tick(double signal) {
        since = Math.min(since + 1, SLOWEST);
        if (signal <= 0 || isSteady(signal) || since < pause(signal)) {
            return false;
        }
        since = 0;
        return true;
    }
}
