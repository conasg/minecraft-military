package com.conasg.modernwarfare.core.comms;

/**
 * The battery of a relay or camera left in the field, as it was last seen. Its land is usually not loaded,
 * so what the battery holds now is worked out from the time that has passed and the sun it had.
 *
 * @param charge   what it held at {@code asOf}
 * @param asOf     game time it was last seen
 * @param sunlight how much open sky its panel sees, 0 to 1; 0 without a panel
 * @param draw     what it uses per tick while no one is watching
 */
public record FieldPower(double charge, long asOf, double sunlight, double draw) {

    public static final double CAPACITY = SolarBatteryCell.DEFAULT_CAPACITY;
    /** A flat battery must recover this much first, so a device does not flicker on and off at dawn. */
    public static final double RESTART_CHARGE = CAPACITY * 0.03;

    private static final int DAY = 24_000;
    private static final int STEP = 200;
    /** After this long it has settled into the same daily rhythm whatever it started with. */
    private static final int LONGEST = DAY * 4;

    /**
     * What it holds now.
     *
     * @param now   game time
     * @param clock time of day now, in ticks after sunrise
     */
    public double chargeAt(long now, long clock) {
        long elapsed = Math.max(0, now - asOf);
        long left = Math.min(elapsed, LONGEST);
        double held = charge;
        while (left > 0) {
            long step = Math.min(STEP, left);
            double sun = sunlight * sun(clock - left + step / 2);
            held = Math.clamp(held + (sun * SolarBatteryCell.DEFAULT_SOLAR_CHARGE_PER_TICK - draw) * step, 0.0, CAPACITY);
            left -= step;
        }
        return held;
    }

    /** Whether a device runs on this charge, given whether it was running before. */
    public static boolean runs(double charge, boolean wasRunning) {
        return wasRunning ? charge > 0.0 : charge >= RESTART_CHARGE;
    }

    /** Strength of the sun on a clear day, 0 to 1, as the game darkens the sky. */
    static double sun(long clock) {
        double turn = Math.floorMod(clock, DAY) / (double) DAY - 0.25;
        return Math.clamp(Math.cos(turn * 2.0 * Math.PI) * 2.0 + 0.5, 0.0, 1.0);
    }
}
