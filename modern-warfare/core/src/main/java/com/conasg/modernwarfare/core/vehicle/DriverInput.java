package com.conasg.modernwarfare.core.vehicle;

/**
 * @param throttle  1 forwards, -1 backwards or braking
 * @param steer     1 left, -1 right
 * @param handbrake locks the wheels
 */
public record DriverInput(double throttle, double steer, boolean handbrake) {

    public static final DriverInput NONE = new DriverInput(0, 0, false);
    /** Nobody at the wheel. */
    public static final DriverInput PARKED = new DriverInput(0, 0, true);
}
