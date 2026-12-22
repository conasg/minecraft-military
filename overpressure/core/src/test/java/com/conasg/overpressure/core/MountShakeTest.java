package com.conasg.overpressure.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.conasg.overpressure.core.physics.MountShake;
import org.junit.jupiter.api.Test;

class MountShakeTest {

    private static double largest(double kPa, double from, double to) {
        double most = 0;
        for (double t = from; t < to; t += 0.005) {
            MountShake s = MountShake.at(kPa, t, 0.5);
            most = Math.max(most, Math.hypot(s.yawDeg(), s.pitchDeg()));
        }
        return most;
    }

    @Test
    void stillUntilTheShockwaveArrives() {
        assertEquals(MountShake.STILL, MountShake.at(50, -0.01, 0));
        assertEquals(0, MountShake.at(50, 0, 0).pitchDeg(), 1e-9);
    }

    @Test
    void harderBlastsShakeMoreButNeverSpinTheCamera() {
        assertTrue(largest(2, 0, 3) > 0.25, "a distant blast is visible");
        assertTrue(largest(20, 0, 3) > 2 * largest(2, 0, 3));
        assertTrue(largest(5000, 0, 3) < 12);
    }

    @Test
    void settlesWithinAFewSeconds() {
        assertTrue(largest(20, 1.0, 1.5) < 0.35 * largest(20, 0, 0.5));
        assertEquals(MountShake.STILL, MountShake.at(5000, 6, 1));
    }

    @Test
    void turnsAwayFromTheBlast() {
        assertTrue(MountShake.at(30, 0.05, 1).yawDeg() < 0, "pushed left by a blast on the right");
        assertTrue(MountShake.at(30, 0.05, -1).yawDeg() > 0);
    }
}
