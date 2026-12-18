package com.conasg.modernwarfare.core.drone;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Behaviours the FPV layer leans on: hover, stick response, top speed, decay, unpowered fall. */
class QuadcopterTest {

    private static final double DT = 1.0 / 20;

    private final DroneConfig config = DroneConfig.defaults();
    private final DroneState hover = new DroneState(new Vec3(0, 80, 0), Vec3.ZERO, 0);

    private DroneState fly(DroneState s, DroneInputs in, double seconds) {
        int steps = (int) Math.round(seconds / DT);
        for (int i = 0; i < steps; i++) {
            s = Quadcopter.step(s, in, config, DT);
        }
        return s;
    }

    @Test
    void neutralSticksHoldAltitude() {
        DroneState after = fly(hover, DroneInputs.NEUTRAL, 5.0);
        assertEquals(80.0, after.position().y(), 0.05, "altitude hold should keep it level");
        assertTrue(after.velocity().length() < 0.05, "should hover, not drift");
    }

    @Test
    void forwardStickReachesTopSpeedAlongHeading() {
        DroneState after = fly(hover, new DroneInputs(1, 0, 0, 0), 8.0);
        // Yaw 0 faces +Z; full forward should approach tiltAccel/damping along +Z.
        assertTrue(after.velocity().z() > config.maxHorizontalSpeed() * 0.9,
                "expected near top speed, got " + after.velocity().z());
        assertTrue(Math.abs(after.velocity().x()) < 0.01, "no sideways drift on pure pitch");
        assertEquals(80.0, after.position().y(), 0.5, "altitude held during the run");
    }

    @Test
    void releasedSticksBleedSpeedBackToHover() {
        DroneState fast = fly(hover, new DroneInputs(1, 0, 0, 0), 6.0);
        DroneState settled = fly(fast, DroneInputs.NEUTRAL, 7.0);
        assertTrue(settled.velocity().horizontalLength() < 0.2,
                "damping should bleed speed off, got " + settled.velocity().horizontalLength());
    }

    @Test
    void climbAndDescendFollowTheCommandedRates() {
        DroneState up = fly(hover, new DroneInputs(0, 0, 1, 0), 3.0);
        assertEquals(config.maxClimbRate(), up.velocity().y(), 0.5);
        DroneState down = fly(hover, new DroneInputs(0, 0, -1, 0), 3.0);
        assertEquals(-config.maxDescentRate(), down.velocity().y(), 0.5);
    }

    @Test
    void yawTurnsTheVelocityFrame() {
        // Quarter-turn right, then full forward: motion should be along the NEW heading.
        DroneState turned = fly(hover, new DroneInputs(0, 0, 0, 1), Math.toRadians(90) / config.maxYawRateRad());
        DroneState after = fly(turned, new DroneInputs(1, 0, 0, 0), 4.0);
        double speed = after.velocity().horizontalLength();
        assertTrue(speed > 10, "should be moving");
        double headingOfVel = Math.atan2(after.velocity().x(), after.velocity().z());
        assertEquals(turned.yawRad(), headingOfVel, 0.05, "velocity should align with the new heading");
    }

    @Test
    void unpoweredFallAccelerometersDownward() {
        DroneState falling = hover;
        for (int i = 0; i < 20; i++) {
            falling = Quadcopter.fall(falling, config, DT);
        }
        assertTrue(falling.velocity().y() < -10, "a dead drone drops");
        assertTrue(falling.position().y() < 80, "and loses altitude");
    }

    @Test
    void nonFiniteDroneInputsAreSanitizedToZero() {
        DroneInputs bad = new DroneInputs(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NaN);
        assertEquals(0.0, bad.pitch());
        assertEquals(0.0, bad.roll());
        assertEquals(0.0, bad.climb());
        assertEquals(0.0, bad.yawRate());
    }
}
