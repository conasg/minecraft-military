package com.conasg.modernwarfare.core.drone;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The rotor spin-up ramp: not ready until the spin-up time has passed, winds back to a dead stop. */
class MotorSpoolTest {

    private static final double DT = 1.0 / 20;

    @Test
    void windsUpOverTheSpinUpTime() {
        double up = 1.0, down = 1.0;
        double spool = 0;
        // Half a second in: spinning up, but not yet at speed (the gate stays shut).
        for (int i = 0; i < 10; i++) {
            spool = MotorSpool.advance(spool, true, DT, up, down);
        }
        assertTrue(spool > 0.3 && spool < 0.7, "mid spin-up: " + spool);
        assertFalse(MotorSpool.ready(spool));

        // Past the spin-up time: at speed and clamped at 1.
        for (int i = 0; i < 20; i++) {
            spool = MotorSpool.advance(spool, true, DT, up, down);
        }
        assertTrue(MotorSpool.ready(spool));
        assertEquals(1.0, spool, 1e-9);
    }

    @Test
    void windsBackDownToAStop() {
        double spool = 1.0;
        for (int i = 0; i < 40; i++) {
            spool = MotorSpool.advance(spool, false, DT, 1.0, 1.0);
        }
        assertEquals(0.0, spool, 1e-9);
        assertFalse(MotorSpool.ready(spool));
    }

    @Test
    void respectsSeparateUpAndDownRates() {
        // A slow spin-up: still climbing after a second that would have completed a 1 s spool.
        double spool = 0;
        for (int i = 0; i < 20; i++) {
            spool = MotorSpool.advance(spool, true, DT, 3.0, 0.5);
        }
        assertFalse(MotorSpool.ready(spool), "3 s spin-up shouldn't finish in 1 s: " + spool);
    }

    @Test
    void zeroDurationIsInstant() {
        assertEquals(1.0, MotorSpool.advance(0.5, true, DT, 0, 1), 1e-9);
        assertEquals(0.0, MotorSpool.advance(0.5, false, DT, 1, 0), 1e-9);
    }
}
