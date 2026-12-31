package com.conasg.modernwarfare.core.vehicle;

/**
 * What makes a vehicle a plane. Speeds are blocks per second, pushes blocks per second squared.
 *
 * @param slowest  the wings just hold it up at this speed, with its nose as high as it will go
 * @param steepest how far the wings can meet the air nose-up before they let go of it, radians
 * @param pull     the hardest it turns, as a share of its weight
 * @param dry      the engine's push without the afterburner
 * @param wet      and with it
 * @param drag     of the clean aircraft, for each block of speed squared
 * @param roll     how fast it rolls, radians per second
 * @param start    seconds to start the engine
 * @param gear     seconds for the wheels to fold away
 * @param guarded  its computer lets it climb only as steeply as it can without getting slow
 */
public record WingSpec(double slowest, double steepest, double pull, double dry, double wet, double drag, double roll,
                       double start, double gear, boolean guarded) {

    /** Below this speed the crew are warned. A guarded one gets there only by mistake, so it may wait longer. */
    public double warnsAt() {
        return slowest * (guarded ? 1.1 : 1.2);
    }

    /** Whether a jet pushes it, and not a propeller. */
    public boolean isJet() {
        return wet > dry;
    }

    /** Whether turbines drive it. They take long to start and long to stop, unlike the piston engine of a small drone. */
    public boolean hasTurbines() {
        return start > 3;
    }

    /** The throttle stops here. Pushed on past it, the afterburner lights. */
    public static final double DRY = 0.8;
    /** What the engine burns flat out without the afterburner, as a share of what it burns with it. */
    private static final double THRIFT = 0.28;

    /** How much of the most it can burn it does at a throttle from 0 to 1. */
    static double burns(double throttle) {
        double lever = Math.clamp(throttle, 0.0, 1.0);
        return lever <= DRY ? THRIFT * Math.pow(lever / DRY, 1.5) : THRIFT + (1 - THRIFT) * (lever - DRY) / (1 - DRY);
    }
}
