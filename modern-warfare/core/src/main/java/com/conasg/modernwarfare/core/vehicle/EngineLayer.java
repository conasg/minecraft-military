package com.conasg.modernwarfare.core.vehicle;

/**
 * One recording of an engine, made at one speed. Several are faded into each other, because speeding a single one up
 * would raise the deep notes of the exhaust too, and make a big engine sound small.
 *
 * @param below  bangs per second of the next slower recording, or 0
 * @param firing bangs per second in this one
 * @param above  bangs per second of the next faster one, or 0
 */
public record EngineLayer(double below, double firing, double above) {

    private static final double STOPPED = 14;
    private static final double RANGE = 76;

    /** Bangs per second at the given revs, from 0 to 1. */
    public static double firingAt(double revs) {
        return STOPPED + RANGE * revs;
    }

    /** How loud this recording is when the engine runs at {@code speed}. The parts always add up to a steady level. */
    public double gain(double speed) {
        double next = speed < firing ? below : above;
        if (next == 0) {
            return 1;
        }
        double away = Math.clamp(Math.log(speed / firing) / Math.log(next / firing), 0, 1);
        return Math.cos(away * Math.PI / 2);
    }

    public double pitch(double speed) {
        return speed / firing;
    }
}
