package com.conasg.modernwarfare.core.medic;

/** What becomes of a body. */
public final class Remains {

    /** Instead of a time: nobody has taken anything from it. */
    public static final long UNTOUCHED = Long.MIN_VALUE;

    private static final double TICKS = 1200;
    /** Minutes in which a body loses about two thirds of its warmth. */
    private static final double COOLS = 6;

    private Remains() {
    }

    /** How much warmer than its surroundings it still is, from 1 to 0. */
    public static double warmth(double ticks) {
        return Math.exp(-Math.max(0, ticks) / (COOLS * TICKS));
    }

    /**
     * Whether it is time for it to go. A body that nobody has taken anything from stays for good. Once somebody has, it goes some
     * time after the last thing was taken, with whatever they left. One that never had anything on it goes as long after they died.
     *
     * @param died    when they died, in ticks
     * @param looted  when somebody last took something, or {@link #UNTOUCHED}
     * @param empty   whether there is nothing on it
     * @param minutes how long it stays from then on
     */
    public static boolean isOver(long now, long died, long looted, boolean empty, int minutes) {
        if (looted == UNTOUCHED && !empty) {
            return false;
        }
        return now - (looted == UNTOUCHED ? died : looted) >= minutes * (long) TICKS;
    }
}
