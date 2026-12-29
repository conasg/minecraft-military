package com.conasg.modernwarfare.core.vehicle;

/**
 * The arm of a {@link SearchRadar} going up and down, and its antenna turning. It only turns while it is up, and faces forwards
 * again before it folds.
 */
public final class RadarMast {

    private static final double ROUND = 360;

    private double up;
    private double upBefore;
    private double spin;
    private double spinBefore;

    public void tick(boolean on) {
        if (spin >= ROUND) {
            spin -= ROUND;
        }
        upBefore = up;
        spinBefore = spin;
        if (spin > 0 || (on && isUp())) {
            spin = Math.min(ROUND, spin + SearchRadar.SPIN);
        } else {
            up = Math.clamp(up + (on ? 1 : -1) / SearchRadar.RISES, 0, 1);
        }
    }

    /** Without the way there, for somebody who comes upon it. */
    public void set(boolean on) {
        up = on ? 1 : 0;
        upBefore = up;
        spin = 0;
        spinBefore = 0;
    }

    /** Whether it can see. */
    public boolean isUp() {
        return up >= 1 - 1e-6;
    }

    /** From 0, folded, to 1, part of the way through a tick. */
    public double up(double partialTick) {
        return upBefore + (up - upBefore) * partialTick;
    }

    /** How far the antenna has turned to the left, in degrees. */
    public double spin(double partialTick) {
        return spinBefore + (spin - spinBefore) * partialTick;
    }
}
