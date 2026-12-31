package com.conasg.overpressure.core.world;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LandChangesTest {

    private static void hole(LandChanges changes, int blocks, long tick) {
        for (int i = 0; i < blocks; i++) {
            changes.note(-5, 60 + i, 20, tick);
        }
    }

    @Test
    void craterIsToldOnceItHasSettled() {
        LandChanges changes = new LandChanges();
        hole(changes, 12, 100);
        assertTrue(changes.settled(100 + LandChanges.SETTLED - 1).isEmpty(), "rubble may still fall");
        assertEquals(List.of(new LandChanges.Patch(-1, 1, 3, 4)), changes.settled(100 + LandChanges.SETTLED));
        assertTrue(changes.isEmpty(), "told only once");
    }

    @Test
    void smallHolesAddUp() {
        LandChanges changes = new LandChanges();
        hole(changes, 6, 0);
        assertTrue(changes.settled(5_000).isEmpty(), "too small to be seen from afar");
        hole(changes, 6, 5_000);
        assertEquals(1, changes.settled(5_000 + LandChanges.SETTLED).size());
    }

    @Test
    void longFireIsToldWhileItBurns() {
        LandChanges changes = new LandChanges();
        int told = 0;
        for (int tick = 0; tick < 3 * LandChanges.LONGEST; tick += 20) {
            changes.note(3, 70, 3, tick);
            told += changes.settled(tick).size();
        }
        assertEquals(2, told, "now and then, not all the time");
    }

    @Test
    void scratchesAreForgotten() {
        LandChanges changes = new LandChanges();
        hole(changes, 1, 0);
        assertTrue(changes.settled(20_000).isEmpty());
        assertTrue(changes.isEmpty());
    }
}
