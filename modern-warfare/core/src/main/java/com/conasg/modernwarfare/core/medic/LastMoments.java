package com.conasg.modernwarfare.core.medic;

/** Somebody who was shot down, and has a little time left in which another player can bring them back. */
public final class LastMoments {

    /** Ticks for which they have to hold the button to give up. */
    public static final int GIVES_UP = 20;
    /** A single blow as hard as this leaves nothing to save. Somebody unhurt has 20. */
    public static final double FATAL = 80;
    private static final double DARK_AT_FIRST = 0.12;

    private LastMoments() {
    }

    /**
     * How dark it is before their eyes, from 0 to 1. It comes slowly and then faster.
     *
     * @param left what share of their time is left
     */
    public static double darkness(double left) {
        double gone = 1 - Math.clamp(left, 0, 1);
        return DARK_AT_FIRST + (1 - DARK_AT_FIRST) * Math.pow(gone, 1.7);
    }

    /** What share of all sounds they no longer hear. */
    public static double deafness(double left) {
        return 0.35 + 0.57 * (1 - Math.clamp(left, 0, 1));
    }

    /** Ticks from one beat of their heart to the next. */
    public static int beat(double left) {
        return (int) Math.round(36 - 20 * Math.clamp(left, 0, 1));
    }

    /** How loud that is. */
    public static double beatLoudness(double left) {
        return 0.35 + 0.65 * Math.clamp(left, 0, 1);
    }
}
