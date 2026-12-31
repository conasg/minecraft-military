package com.conasg.modernwarfare.core.uniform;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MaskBreathTest {

    private static int breaths(MaskBreath breath, int ticks, boolean running) {
        int in = 0;
        MaskBreath.Sound last = MaskBreath.Sound.NONE;
        for (int i = 0; i < ticks; i++) {
            MaskBreath.Sound now = breath.advance(true, running);
            if (now != MaskBreath.Sound.NONE) {
                assertNotEquals(last, now, "in and out take turns");
                last = now;
            }
            in += now == MaskBreath.Sound.IN ? 1 : 0;
        }
        return in;
    }

    @Test
    void aRunMakesItQuickAndRestSlowsIt() {
        MaskBreath breath = new MaskBreath();
        int calm = breaths(breath, 1200, false);
        assertTrue(calm >= 12 && calm <= 16, "a minute at rest: " + calm);
        double quiet = breath.volume();
        breaths(breath, 200, true);
        int hard = breaths(breath, 1200, true);
        assertTrue(hard >= 30 && hard <= 36, "a minute on the run: " + hard);
        assertTrue(breath.volume() > quiet);
        breaths(breath, 300, false);
        assertEquals(quiet, breath.volume(), 1e-9);
    }

    @Test
    void withoutAMaskThereIsNothingToHear() {
        MaskBreath breath = new MaskBreath();
        for (int i = 0; i < 400; i++) {
            assertEquals(MaskBreath.Sound.NONE, breath.advance(false, true));
        }
    }
}
