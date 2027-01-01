package com.conasg.modernwarfare.core.medic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LastMomentsTest {

    /** They can still look round for help at half time, and see nothing any more at the end. */
    @Test
    void itGoesSlowlyBlack() {
        assertTrue(LastMoments.darkness(1) < 0.2);
        assertTrue(LastMoments.darkness(0.5) < 0.5);
        assertEquals(1, LastMoments.darkness(0), 1e-9);
        for (double left = 1; left > 0.01; left -= 0.01) {
            assertTrue(LastMoments.darkness(left - 0.01) > LastMoments.darkness(left));
            assertTrue(LastMoments.darkness(left - 0.01) - LastMoments.darkness(left) < 0.02, "no jump");
            assertTrue(LastMoments.deafness(left) < 1 && LastMoments.beat(left) >= LastMoments.beat(1));
        }
    }

    @Test
    void thePaddlesArePressedDownBeforeTheShock() {
        assertEquals(0, Defibrillator.press(0, false), 1e-9);
        assertEquals(1, Defibrillator.press(Defibrillator.CHARGES * 0.5, false), 1e-9);
        assertEquals(1, Defibrillator.press(0, true), 1e-9);
        assertEquals(0, Defibrillator.press(20, true), 1e-9);
    }
}
