package com.conasg.modernwarfare.core.drone;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DroneCollisionTest {

    @Test
    void freeMovementRetainsAllVelocity() {
        Vec3 velocity = new Vec3(3, -2, 4);

        DroneCollision.Result result = DroneCollision.resolve(velocity, false, false);

        assertEquals(velocity, result.velocity());
        assertEquals(0, result.shedSpeed(), 1.0e-9);
    }

    @Test
    void horizontalClipStopsPlanarMotionAndMeasuresItsMagnitude() {
        DroneCollision.Result result = DroneCollision.resolve(new Vec3(3, 2, 4), true, false);

        assertEquals(new Vec3(0, 2, 0), result.velocity());
        assertEquals(5, result.shedSpeed(), 1.0e-9);
    }

    @Test
    void simultaneousClipsAccumulateHorizontalAndVerticalImpactSpeed() {
        DroneCollision.Result result = DroneCollision.resolve(new Vec3(3, -2, 4), true, true);

        assertEquals(Vec3.ZERO, result.velocity());
        assertEquals(7, result.shedSpeed(), 1.0e-9);
    }
}
