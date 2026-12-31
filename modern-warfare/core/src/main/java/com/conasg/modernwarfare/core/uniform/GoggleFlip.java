package com.conasg.modernwarfare.core.uniform;

/**
 * Night vision goggles being pulled down before the eyes or pushed up again. A hand goes up to them first, takes them along
 * and comes down after. Changing one's mind half way makes no jump.
 */
public final class GoggleFlip {
    /** Ticks for the hand to get up there, and to come down again. */
    public static final double REACH = 5;
    /** Ticks for the goggles to swing all the way. */
    public static final double SWING = 4;
    /** They are of use from here on. */
    private static final double AT_THE_EYES = 0.85;

    private double hand;
    private double swing;

    public GoggleFlip(boolean down) {
        swing = down ? 1 : 0;
    }

    /**
     * Lets time pass.
     *
     * @return whether they have just come to rest
     */
    public boolean advance(double ticks, boolean down) {
        double goal = down ? 1 : 0;
        if (swing == goal) {
            hand = Math.max(0, hand - ticks / REACH);
            return false;
        }
        double left = ticks - (1 - hand) * REACH;
        hand = Math.min(1, hand + ticks / REACH);
        if (left > 0) {
            double step = left / SWING;
            swing = down ? Math.min(1, swing + step) : Math.max(0, swing - step);
        }
        return swing == goal;
    }

    /** Where the hand is: from 0, wherever it was, to 1, at the goggles. */
    public double hand() {
        return smooth(hand);
    }

    /** From 0, up on the helmet, to 1, before the eyes. */
    public double swing() {
        return smooth(swing);
    }

    /** Whether one sees through them. */
    public boolean isAtTheEyes() {
        return swing() > AT_THE_EYES;
    }

    /** Whether anything moves. */
    public boolean isBusy() {
        return hand > 0;
    }

    private static double smooth(double t) {
        return t * t * (3 - 2 * t);
    }
}
