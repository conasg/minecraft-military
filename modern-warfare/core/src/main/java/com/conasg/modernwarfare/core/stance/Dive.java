package com.conasg.modernwarfare.core.stance;

/**
 * Throwing oneself to the ground out of a walk or a run: a short, low leap the way somebody was going, and a slide on the
 * belly. Distances are in blocks and times in ticks.
 *
 * @param x  how far it goes in the first tick, and {@code z} likewise
 * @param up how fast it leaves the ground
 */
public record Dive(double x, double z, double up) {

    /** Slower than this nobody has the way on them to dive. A walk is 0.216, a run 0.28 and sneaking 0.065. */
    public static final double SLOWEST = 0.15;
    private static final double FASTEST = 0.6;
    private static final double GAINS = 1.25;
    private static final double PUSH = 0.06;
    private static final double RISES = 0.08;
    private static final double RISES_WITH_SPEED = 0.43;
    /** What is left of the speed after each tick on the belly. */
    private static final double SLIDES = 0.76;
    /** Slower than this they lie still. */
    private static final double STILL = 0.04;
    /** From straight ahead to somewhat behind the shoulder, as the cosine of the angle. Nobody dives backwards. */
    private static final double BEHIND = -0.3;
    /** Ticks for which the ground they leap from does not count as landing. */
    public static final int LEAVES = 2;
    /** Ticks in which the view nods down and comes up again, and by how many degrees. */
    private static final double NODS = 12;
    private static final double NOD = 6;

    /**
     * Whether somebody who moves like this dives when they lie down.
     *
     * @param ahead how much of it is toward where they look
     */
    public static boolean fits(double speed, double ahead) {
        return speed >= SLOWEST && ahead >= BEHIND * speed;
    }

    public static Dive from(double x, double z) {
        double speed = Math.hypot(x, z);
        double leap = Math.min(FASTEST, speed * GAINS + PUSH) / Math.max(speed, 1e-6);
        return new Dive(x * leap, z * leap, RISES + RISES_WITH_SPEED * Math.min(speed, 0.3));
    }

    /** What share of the last tick's way they slide in the next one. 0 once they lie still. */
    public static double slides(double moved) {
        return moved * SLIDES < STILL ? 0 : SLIDES;
    }

    /** How far the view is turned down, in degrees. */
    public static double nod(double ticks) {
        double wave = ticks <= 0 || ticks >= NODS ? 0 : Math.sin(Math.PI * ticks / NODS);
        return NOD * wave * wave;
    }
}
