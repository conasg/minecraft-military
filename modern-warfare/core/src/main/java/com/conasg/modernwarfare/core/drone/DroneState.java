package com.conasg.modernwarfare.core.drone;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * Kinematic state of a quadcopter: position, velocity, and the body yaw (radians, the
 * {@code atan2(x, z)} convention shared with the rest of the core). Pitch/roll are not state —
 * in angle mode the airframe's visual tilt is just a function of commanded acceleration, which
 * the renderer derives.
 */
public record DroneState(Vec3 position, Vec3 velocity, double yawRad) {
}
