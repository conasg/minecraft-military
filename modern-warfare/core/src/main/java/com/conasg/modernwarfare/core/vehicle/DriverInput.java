package com.conasg.modernwarfare.core.vehicle;

/**
 * @param throttle  1 forwards, -1 backwards or braking
 * @param steer     1 left, -1 right
 * @param handbrake locks the wheels
 * @param climb     for aircraft, 1 up and -1 down
 * @param slide     for helicopters, 1 left and -1 right without turning
 */
public record DriverInput(double throttle, double steer, boolean handbrake, double climb, double slide) {

    public DriverInput(double throttle, double steer, boolean handbrake) {
        this(throttle, steer, handbrake, 0, 0);
    }

    public static final DriverInput NONE = new DriverInput(0, 0, false);
    /** Nobody at the wheel. */
    public static final DriverInput PARKED = new DriverInput(0, 0, true);
}
