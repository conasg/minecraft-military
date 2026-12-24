package com.conasg.modernwarfare.core.vehicle;

/** Turns road speed into engine speed, for how much it burns. What it sounds like is {@link EngineRunner}. */
public final class EngineNote {

    private static final double IDLE = 0.18;
    /** Revs fall this far when it changes up. */
    private static final double SHIFT_DROP = 0.55;

    private EngineNote() {
    }

    /** From about 0.2 at idle to 1 flat out. */
    public static double revs(VehicleSpec.Engine engine, double speed, double throttle) {
        double fast = Math.abs(speed);
        double top = speed < 0 ? engine.reverse() : engine.topSpeed();
        int gears = speed < 0 ? 1 : engine.gears();
        double gearTop = top * Math.pow(SHIFT_DROP, gears - 1);
        for (int gear = 1; gear < gears && fast > gearTop * 0.92; gear++) {
            gearTop /= SHIFT_DROP;
        }
        return Math.clamp(Math.max(IDLE + 0.22 * Math.abs(throttle), fast / gearTop), IDLE, 1.0);
    }
}
