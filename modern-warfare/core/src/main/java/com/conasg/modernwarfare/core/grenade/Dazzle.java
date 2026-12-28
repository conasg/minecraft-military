package com.conasg.modernwarfare.core.grenade;

/**
 * What a flashbang does to somebody.
 *
 * @param blind    ticks until they see again
 * @param ringing  ticks until they hear properly again
 * @param strength how badly it hit them, from 0 to 1
 */
public record Dazzle(int blind, int ringing, double strength) {

    public static final Dazzle NONE = new Dazzle(0, 0, 0);

    /** Within this many blocks it is at its worst, and beyond the other it does nothing. */
    private static final double WORST = 5;
    private static final double SEEN = 26;
    private static final double HEARD = 18;
    private static final int LONGEST_BLIND = 110;
    private static final int LONGEST_RINGING = 200;
    /** Light off the walls reaches even an eye that looks away. */
    private static final double BEHIND = 0.30;
    /** What a wall lets through of the bang. */
    private static final double THROUGH_WALLS = 0.35;

    /**
     * @param distance blocks from the flash to the eyes
     * @param gaze     1 when looking straight at it, -1 when looking the other way
     * @param inSight  whether nothing solid is in between
     */
    public static Dazzle of(double distance, double gaze, boolean inSight) {
        double heard = near(distance, HEARD) * (inSight ? 1 : THROUGH_WALLS);
        double seen = inSight ? near(distance, SEEN) * (BEHIND + (1 - BEHIND) * Math.clamp((gaze + 0.2) / 1.0, 0, 1)) : 0;
        return new Dazzle((int) Math.round(LONGEST_BLIND * seen), (int) Math.round(LONGEST_RINGING * heard), Math.max(seen, heard));
    }

    private static double near(double distance, double reach) {
        return Math.clamp((reach - distance) / (reach - WORST), 0, 1);
    }

    /** Ticks for which a creature stands there and does nothing. A bang behind a wall only makes it start. */
    public int stuns() {
        return (int) Math.round(140 * strength * strength);
    }
}
