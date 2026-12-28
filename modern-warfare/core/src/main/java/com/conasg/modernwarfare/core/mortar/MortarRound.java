package com.conasg.modernwarfare.core.mortar;

/** A round on its way down the tube, and the pause before the next one may follow. */
public final class MortarRound {

    /** From the hand that lets go of it to the shot. */
    public static final int FALLS = 9;
    /** For the first of these it still hangs over the mouth. */
    public static final int HELD = 4;
    /** From the shot until the next one may go in. */
    public static final int PAUSE = 22;

    private int left;

    /** @return whether there was room for it */
    public boolean drop() {
        if (left > 0) {
            return false;
        }
        left = FALLS + PAUSE;
        return true;
    }

    /** @return whether it reaches the bottom and is fired in this tick */
    public boolean tick() {
        if (left == 0) {
            return false;
        }
        left--;
        return left == PAUSE;
    }

    /** Whether one is in there now. */
    public boolean isLoaded() {
        return left > PAUSE;
    }

    public boolean isBusy() {
        return left > 0;
    }

    /** How far down it is after some ticks: 0 while it hangs over the mouth, 1 at the bottom. */
    public static double depth(double ticks) {
        double t = Math.clamp((ticks - HELD) / (FALLS - HELD), 0, 1);
        return t * t;
    }
}
