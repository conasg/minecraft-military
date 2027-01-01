package com.conasg.modernwarfare.core.medic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RemainsTest {

    @Test
    void aBodyCoolsOverSomeMinutes() {
        assertEquals(1, Remains.warmth(0), 1e-9);
        assertTrue(Remains.warmth(1200) > 0.8, "still warm after a minute");
        assertTrue(Remains.warmth(20 * 1200) < 0.05, "cold after twenty");
    }

    @Test
    void aBodyStaysUntilItIsLooted() {
        long year = 365L * 24 * 60 * 1200;
        assertFalse(Remains.isOver(year, 0, Remains.UNTOUCHED, false, 30), "nobody has touched it");
        assertFalse(Remains.isOver(year + 29 * 1200, 0, year, false, 30), "looted a moment ago");
        assertTrue(Remains.isOver(year + 30 * 1200, 0, year, false, 30), "it goes with what was left on it");
        assertTrue(Remains.isOver(year + 30 * 1200, 0, year, true, 30));
    }

    @Test
    void aBodyWithNothingOnItDoesNotStayForGood() {
        assertFalse(Remains.isOver(100 + 29 * 1200, 100, Remains.UNTOUCHED, true, 30));
        assertTrue(Remains.isOver(100 + 30 * 1200, 100, Remains.UNTOUCHED, true, 30));
    }
}
