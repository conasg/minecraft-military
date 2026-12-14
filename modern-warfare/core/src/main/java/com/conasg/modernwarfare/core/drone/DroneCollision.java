package com.conasg.modernwarfare.core.drone;

import com.conasg.modernwarfare.core.math.Vec3;

/** Translates axis-clipped movement into retained velocity and total impact speed. */
public final class DroneCollision {

    private DroneCollision() {
    }

    public static Result resolve(Vec3 velocity, boolean horizontalCollision, boolean verticalCollision) {
        double shedSpeed = 0;
        if (horizontalCollision) {
            shedSpeed += Math.hypot(velocity.x(), velocity.z());
            velocity = new Vec3(0, velocity.y(), 0);
        }
        if (verticalCollision) {
            shedSpeed += Math.abs(velocity.y());
            velocity = velocity.withY(0);
        }
        return new Result(velocity, shedSpeed);
    }

    public record Result(Vec3 velocity, double shedSpeed) {
    }
}
