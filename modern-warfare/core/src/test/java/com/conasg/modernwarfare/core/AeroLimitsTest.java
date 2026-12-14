package com.conasg.modernwarfare.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AeroLimitsTest {

    private final MissileConfig c = MissileConfig.defaults();

    @Test
    void turnAuthorityVanishesAtLowSpeed() {
        // The core realism property: a near-stationary missile can barely steer.
        assertEquals(0.0, AeroLimits.maxTurnRate(0.0, c), 1e-9);
        double slow = AeroLimits.maxTurnRate(3.0, c);
        double fast = AeroLimits.maxTurnRate(c.terminalSpeed(), c);
        assertTrue(slow < fast * 0.5, "slow turn rate (" + slow + ") should be far below fast (" + fast + ")");
    }

    @Test
    void lateralAccelIsAeroLimitedBelowCornerAndGLimitedAbove() {
        // Below the corner speed it's the aero term (grows with v²); above, the structural cap.
        double lowSpeed = 10;
        assertEquals(c.aeroTurnCoeff() * lowSpeed * lowSpeed, AeroLimits.maxLateralAccel(lowSpeed, c), 1e-9);

        double highSpeed = 200;
        assertEquals(c.maxStructuralLateralAccel(), AeroLimits.maxLateralAccel(highSpeed, c), 1e-9);
    }

    @Test
    void minControlSpeedBalancesGravity() {
        double v = AeroLimits.minControlSpeed(c);
        // At minControlSpeed the aero lateral accel exactly equals gravity.
        assertEquals(c.gravity(), AeroLimits.maxLateralAccel(v, c), 1e-6);
    }

    @Test
    void dragGrowsWithSpeedSquared() {
        assertEquals(4 * AeroLimits.dragDecel(10, c), AeroLimits.dragDecel(20, c), 1e-9);
    }

    @Test
    void terminalSpeedIsWhereThrustBalancesDrag() {
        double vt = c.terminalSpeed();
        assertEquals(c.maxThrustAccel(), AeroLimits.dragDecel(vt, c), 1e-9);
    }
}
