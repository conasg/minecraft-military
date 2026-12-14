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
        pitch = Vec3.clamp(pitch, -1, 1);
        roll = Vec3.clamp(roll, -1, 1);
        climb = Vec3.clamp(climb, -1, 1);
        yawRate = Vec3.clamp(yawRate, -1, 1);
    }
}
