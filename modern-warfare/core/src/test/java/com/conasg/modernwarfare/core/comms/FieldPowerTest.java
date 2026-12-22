package com.conasg.modernwarfare.core.comms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FieldPowerTest {

    private static final int NOON = 6_000;
    private static final int MIDNIGHT = 18_000;
    private static final double FULL = FieldPower.CAPACITY;

    @Test
    void theSunFollowsTheClock() {
        assertEquals(1, FieldPower.sun(NOON), 1e-9);
        assertEquals(0, FieldPower.sun(MIDNIGHT), 1e-9);
        assertEquals(FieldPower.sun(NOON), FieldPower.sun(NOON + 24_000L * 7), 1e-9);
        assertEquals(FieldPower.sun(3_000), FieldPower.sun(3_000 - 24_000L), 1e-9);
    }

    @Test
    void withoutSunItRunsFlatOnTimeAndNotBelowEmpty() {
        FieldPower dark = new FieldPower(10_000, 500, 0, 1);
        assertEquals(10_000, dark.chargeAt(500, 0), 1e-9);
        assertEquals(6_000, dark.chargeAt(4_500, 0), 1e-6);
        assertEquals(0, dark.chargeAt(1_000_000_000L, 0), 1e-9);
    }

    @Test
    void aRelayInTheOpenLastsForever() {
        double lowest = FULL;
        FieldPower relay = new FieldPower(FULL, 0, 1, 1);
        for (long t = 0; t < 24_000L * 6; t += 500) {
            lowest = Math.min(lowest, relay.chargeAt(t, t));
        }
        assertTrue(lowest > FULL * 0.4, "survives the night with " + lowest);
    }

    @Test
    void chargingInTheShadeIsSlower() {
        double open = new FieldPower(0, 0, 1, 0.2).chargeAt(3_000, NOON);
        double shade = new FieldPower(0, 0, 0.5, 0.2).chargeAt(3_000, NOON);
        assertTrue(shade > 1_000 && open > shade * 1.8, open + " against " + shade);
    }

    /** Looking twice must not change the answer much, since land loads and unloads at any moment. */
    @Test
    void lookingInBetweenChangesNothing() {
        FieldPower start = new FieldPower(12_000, 0, 0.8, 0.6);
        double held = start.chargeAt(7_000, 7_000);
        double inTwo = new FieldPower(held, 7_000, 0.8, 0.6).chargeAt(20_000, 20_000);
        assertEquals(start.chargeAt(20_000, 20_000), inTwo, 60);
    }

    @Test
    void aFlatBatteryDoesNotFlicker() {
        assertTrue(FieldPower.runs(1, true));
        assertFalse(FieldPower.runs(0, true));
        assertFalse(FieldPower.runs(1, false));
        assertTrue(FieldPower.runs(FieldPower.RESTART_CHARGE, false));
    }

    @Test
    void aClockSetBackIsHarmless() {
        assertEquals(500, new FieldPower(500, 9_000, 1, 1).chargeAt(100, 100), 1e-9);
    }
}
