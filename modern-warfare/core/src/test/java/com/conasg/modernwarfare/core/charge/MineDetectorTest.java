package com.conasg.modernwarfare.core.charge;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MineDetectorTest {

    private static final double WALK = 4.317 / 20;
    private static final double SNEAK = 1.295 / 20;

    private static int beeps(double signal, int ticks) {
        MineDetector detector = new MineDetector();
        int beeps = 0;
        for (int i = 0; i < ticks; i++) {
            beeps += detector.tick(signal) ? 1 : 0;
        }
        return beeps;
    }

    @Test
    void theNearerTheFaster() {
        int before = 0;
        for (double away = 1.8; away > 0.5; away -= 0.2) {
            int now = beeps(MineDetector.signal(ChargeKind.ANTI_TANK_MINE, away), 200);
            assertTrue(now >= before, "slower at " + away);
            before = now;
        }
        assertTrue(before > 3 * beeps(0.01, 200));
        assertEquals(0, beeps(0, 200));
    }

    @Test
    void rightAboveItIsOneSteadyTone() {
        for (ChargeKind kind : ChargeKind.values()) {
            double signal = MineDetector.signal(kind, kind.radius() * 0.5);
            assertEquals(kind != ChargeKind.C4, MineDetector.isSteady(signal), kind.id());
            assertEquals(kind == ChargeKind.C4 ? 0 : MineDetector.LAMPS, MineDetector.lamps(signal));
            assertEquals(0, beeps(signal, 100), "a tone and no beeps besides");
        }
    }

    @Test
    void lampsComeOnOneByOne() {
        int before = 0;
        for (double signal = 0; signal <= 1; signal += 0.01) {
            int now = MineDetector.lamps(signal);
            assertTrue(now == before || now == before + 1, "from " + before + " to " + now);
            before = now;
        }
        assertEquals(MineDetector.LAMPS, before);
    }

    /** How many seconds are left from the first beep until they stand on it. */
    private static double warning(ChargeKind kind, double speed) {
        MineDetector detector = new MineDetector();
        for (double feet = -6; feet < 0; feet += speed) {
            if (detector.tick(MineDetector.signal(kind, Math.abs(feet + MineDetector.AHEAD)))) {
                return -feet / speed / 20;
            }
        }
        return 0;
    }

    @Test
    void whoGoesSlowlyHasTimeToStop() {
        assertTrue(warning(ChargeKind.ANTI_PERSONNEL_MINE, SNEAK) > 1.8);
        assertTrue(warning(ChargeKind.ANTI_PERSONNEL_MINE, WALK) > 0.5);
        assertTrue(warning(ChargeKind.ANTI_TANK_MINE, SNEAK) > 2.4);
    }

    @Test
    void aMineBesideThePathIsMissedWithoutSweeping() {
        assertFalse(MineDetector.signal(ChargeKind.ANTI_PERSONNEL_MINE, 1.2) > 0);
    }
}
