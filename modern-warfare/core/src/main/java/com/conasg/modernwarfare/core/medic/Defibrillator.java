package com.conasg.modernwarfare.core.medic;

/** Two paddles on a battery, that bring back somebody in their {@link LastMoments}. */
public final class Defibrillator {

    /** How many shocks a full battery gives. */
    public static final int SHOCKS = 10;
    /** Ticks for which it charges before each of them. */
    public static final int CHARGES = 30;
    /** How far away the body may be, in blocks from the eyes, and how far past it one may look. */
    public static final double REACH = 3.2;
    public static final double BESIDE = 0.9;
    /** The health they come back with, of 20. */
    public static final float HEALTH = 8;

    private Defibrillator() {
    }

    /**
     * How far the paddles are pressed down onto the chest, from 0 to 1.
     *
     * @param ticks since it began to charge, or since the shock if {@code after}
     */
    public static double press(double ticks, boolean after) {
        double p = after ? 1 - ticks / 10 : ticks / 9;
        p = Math.clamp(p, 0, 1);
        return p * p * (3 - 2 * p);
    }
}
