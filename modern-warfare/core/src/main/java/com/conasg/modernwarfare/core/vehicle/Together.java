package com.conasg.modernwarfare.core.vehicle;

/**
 * Several shells from one gun that all land at the same moment. The first is thrown as high as it will go, and each
 * one after it on a lower and quicker arc. How long loading takes is not known beforehand, as a loader may come or go,
 * so each arc is chosen once the shell before it has left.
 */
public final class Together {

    /** The most that a real howitzer manages. */
    public static final int MOST = 5;
    /** Time kept in hand, in ticks: a gun that is ready early can wait, one that is late cannot catch up. */
    private static final int IN_HAND = 6;
    private static final double TICKS = 20;

    private final double shortest;
    private int left;
    private double seconds;
    private double landing = Double.NaN;

    /**
     * @param shortest the quickest arc there is, in seconds
     * @param longest  the slowest
     * @param shells   how many to fire, if there is time
     */
    public Together(double shortest, double longest, int shells) {
        this.shortest = shortest;
        this.seconds = longest;
        this.left = shells;
    }

    /** How many can land together if loading takes this many ticks. */
    public static int count(double shortest, double longest, double loading) {
        return (int) Math.clamp(1 + Math.floor((longest - shortest) * TICKS / (loading + IN_HAND)), 1, MOST);
    }

    public boolean isOver() {
        return left <= 0 || seconds < shortest;
    }

    /** How long the next shell should fly. */
    public double seconds() {
        return seconds;
    }

    /** Whether it is time for the next one. */
    public boolean isDue(long now) {
        return Double.isNaN(landing) || now >= landing - seconds * TICKS;
    }

    /**
     * One has left.
     *
     * @param flight  how many seconds it will take
     * @param loading ticks until the next is loaded
     */
    public void fired(long now, double flight, double loading) {
        if (Double.isNaN(landing)) {
            landing = now + flight * TICKS;
        }
        left--;
        next(now, loading);
    }

    /** If the gun was not ready in time, takes a quicker arc. */
    public void keepUp(long now, double loading) {
        if (!Double.isNaN(landing) && now > landing - seconds * TICKS + 1) {
            next(now, loading);
        }
    }

    private void next(long now, double loading) {
        seconds = (landing - now - loading - IN_HAND) / TICKS;
    }
}
