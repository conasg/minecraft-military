package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * @param throttle  1 forwards, -1 backwards or braking
 * @param steer     1 left, -1 right
 * @param handbrake locks the wheels
 * @param climb     for aircraft, 1 up and -1 down
 * @param slide     for helicopters, 1 left and -1 right without turning
 * @param aim       for planes, which way in the world the pilot wants to go. No length if they do not say
 */
public record DriverInput(double throttle, double steer, boolean handbrake, double climb, double slide, Vec3 aim) {

    public DriverInput(double throttle, double steer, boolean handbrake, double climb, double slide) {
        this(throttle, steer, handbrake, climb, slide, Vec3.ZERO);
    }

    /** In the seat of a plane. */
    public static DriverInput flying(double throttle, double steer, boolean handbrake, Vec3 aim) {
        return new DriverInput(throttle, steer, handbrake, 0, 0, aim);
    }

    public DriverInput(double throttle, double steer, boolean handbrake) {
        this(throttle, steer, handbrake, 0, 0, Vec3.ZERO);
    }

    public static final DriverInput NONE = new DriverInput(0, 0, false);
    /** Nobody at the wheel. */
    public static final DriverInput PARKED = new DriverInput(0, 0, true);
}
