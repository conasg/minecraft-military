package com.conasg.modernwarfare.core.drone;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * One frame of operator stick state, each axis in [-1, 1] (clamped on construction).
 *
 * @param pitch   forward(+) / back(−) — tilt along the body's forward axis
 * @param roll    right(+) / left(−) strafe
 * @param climb   up(+) / down(−) vertical-rate command; 0 = altitude hold
 * @param yawRate rudder: clockwise(+) viewed from above
 */
public record DroneInputs(double pitch, double roll, double climb, double yawRate) {

    public static final DroneInputs NEUTRAL = new DroneInputs(0, 0, 0, 0);

    public DroneInputs {
        pitch = sanitizeAxis(pitch);
        roll = sanitizeAxis(roll);
        climb = sanitizeAxis(climb);
        yawRate = sanitizeAxis(yawRate);
    }

    private static double sanitizeAxis(double v) {
        return Double.isFinite(v) ? Vec3.clamp(v, -1, 1) : 0.0;
    }
}
