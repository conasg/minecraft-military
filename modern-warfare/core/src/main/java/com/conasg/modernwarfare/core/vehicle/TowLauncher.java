package com.conasg.modernwarfare.core.vehicle;

/** Swings a missile launcher out and back, and says what keeps it from firing. */
public final class TowLauncher {

    /** Why it will not fire. */
    public enum Snag { NONE, EMPTY, FLYING, SWINGING, MOVING }

    /** Slower than this counts as standing still, in blocks per second. The wire will not stand more. */
    public static final double STILL = 0.4;

    private final TowSpec spec;
    private int out;

    public TowLauncher(TowSpec spec) {
        this.spec = spec;
    }

    public TowSpec spec() {
        return spec;
    }

    /** One tick of its motor. */
    public void tick(boolean wanted) {
        out = Math.clamp(out + (wanted ? 1 : -1), 0, spec.swingTicks());
    }

    /** How far out it is, from 0, folded, to 1. */
    public double open() {
        return (double) out / spec.swingTicks();
    }

    public boolean isFolded() {
        return out == 0;
    }

    public int ticks() {
        return out;
    }

    public void setTicks(int ticks) {
        out = Math.clamp(ticks, 0, spec.swingTicks());
    }

    /**
     * @param missiles how many are left in it
     * @param flying   whether one is being steered
     * @param speed    of the vehicle
     */
    public Snag snag(int missiles, boolean flying, double speed) {
        if (flying) {
            return Snag.FLYING;
        }
        if (missiles == 0) {
            return Snag.EMPTY;
        }
        if (Math.abs(speed) > STILL) {
            return Snag.MOVING;
        }
        return out < spec.swingTicks() ? Snag.SWINGING : Snag.NONE;
    }
}
