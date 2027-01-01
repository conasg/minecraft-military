package com.conasg.modernwarfare.core.flare;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RoofTest {

    private static final int LOWEST = -64;

    @Test
    void openGroundIsSolid() {
        Roof ground = Roof.of(63, LOWEST, y -> y <= 63);
        assertEquals(new Roof(64, Roof.SOLID, 0), ground);
        assertEquals(64, ground.floor());
    }

    @Test
    void lightGetsInUnderABridge() {
        Roof bridge = Roof.of(75, LOWEST, y -> y <= 63 || y == 74 || y == 75);
        assertEquals(76, bridge.top());
        assertEquals(74, bridge.under());
        assertEquals(64, bridge.floor());
    }

    @Test
    void glassOnTopIsNoRoof() {
        // Glass is the highest block there, but only the beam below it stops light
        Roof roof = Roof.of(70, LOWEST, Set.of(68, 60)::contains);
        assertEquals(69, roof.top());
        assertEquals(68, roof.under());
        assertEquals(61, roof.floor());
    }

    @Test
    void aThickRoofHasNoUnderside() {
        assertEquals(Roof.SOLID, Roof.of(80, LOWEST, y -> y > 80 - Roof.THICKEST - 1 || y < 50).thick());
        assertEquals(Roof.THICKEST, Roof.of(80, LOWEST, y -> y > 80 - Roof.THICKEST || y < 50).thick());
    }

    @Test
    void theEndOfTheWorldIsTheEnd() {
        assertEquals(new Roof(LOWEST, Roof.SOLID, 0), Roof.of(LOWEST + 5, LOWEST, y -> false));
        assertEquals(LOWEST, Roof.of(LOWEST + 5, LOWEST, y -> y == LOWEST + 5).floor());
    }
}
