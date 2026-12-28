package com.conasg.modernwarfare.core.gun;

/**
 * What comes out behind a launcher. The rocket pushes nobody back, because just as much is thrown out to the rear: a cone of hot gas
 * that kills close by. If there is no room for it, it comes back at whoever fired.
 */
public final class BackBlast {

    /** How far it reaches, in blocks. */
    public static final double REACH = 10;
    /** A wall nearer than this throws it back. */
    public static final double ROOM = 3;
    /** A missile that is only thrown out, and lights its motor later, needs this much less room and does this much less harm. */
    private static final double SOFT_ROOM = 3;
    private static final double SOFTLY = 0.4;
    /** Half as wide as the cone where it begins, and how much wider it gets with each block. */
    private static final double MOUTH = 0.5;
    private static final double OPENS = 0.45;
    private static final double WORST = 45;
    private static final double OFF_A_WALL = 14;
    private static final double INDOORS = 9;
    /** With less of the surroundings open than this, somebody stands indoors. */
    private static final double OPEN = 0.16;
    /** It hurts badly but does not kill somebody in good health. */
    private static final double MOST = 17;

    private BackBlast() {
    }

    /**
     * What it does to somebody behind the tube.
     *
     * @param behind how far they are along the line of the tube
     * @param aside  how far they are off that line
     */
    public static double hurts(double behind, double aside) {
        double wide = MOUTH + OPENS * behind;
        if (behind < 0 || behind >= REACH || aside >= wide) {
            return 0;
        }
        double left = 1 - behind / REACH;
        return WORST * left * left * (1 - 0.5 * aside / wide);
    }

    /** The same behind a tube that only throws its missile out. */
    public static double hurtsSoftly(double behind, double aside) {
        return SOFTLY * hurts(behind * 2, aside * 2);
    }

    /** What such a tube does to whoever fires it. It can be used indoors, but not with the back to a wall. */
    public static double comesBackSoftly(double gap) {
        return SOFTLY * comesBack(gap * SOFT_ROOM, 1);
    }

    /**
     * What it does to whoever fires.
     *
     * @param gap  how far behind the tube there is a wall
     * @param open how much of the surroundings is open, from 0 to 1
     */
    public static double comesBack(double gap, double open) {
        double wall = OFF_A_WALL * Math.max(0, 1 - Math.max(0, gap) / ROOM);
        double room = INDOORS * Math.max(0, 1 - open / OPEN);
        return Math.min(MOST, wall + room);
    }
}
