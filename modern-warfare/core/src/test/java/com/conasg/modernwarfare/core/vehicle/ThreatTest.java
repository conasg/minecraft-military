package com.conasg.modernwarfare.core.vehicle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

class ThreatTest {

    private static final Vec3 AIRCRAFT = new Vec3(100, 50, 100);

    private static Threat missile(Vec3 from, Vec3 velocity) {
        return new Threat(Threat.Kind.MISSILE, AIRCRAFT.add(from), velocity);
    }

    @Test
    void timeLeftCountsBothSpeeds() {
        Threat behind = missile(new Vec3(0, 0, -100), new Vec3(0, 0, 100));
        assertEquals(1, behind.seconds(AIRCRAFT, Vec3.ZERO), 1e-9);
        assertEquals(2, behind.seconds(AIRCRAFT, new Vec3(0, 0, 50)), 1e-9);
        assertEquals(Double.POSITIVE_INFINITY, behind.seconds(AIRCRAFT, new Vec3(0, 0, 120)));
        assertFalse(Threat.isTimeForDecoys(3));
        assertTrue(Threat.isTimeForDecoys(1.5));
    }

    @Test
    void beepsHurry() {
        assertTrue(Threat.beepTicks(Double.POSITIVE_INFINITY) > Threat.beepTicks(3));
        assertTrue(Threat.beepTicks(3) > Threat.beepTicks(1));
        assertTrue(Threat.beepTicks(0) >= 2);
    }

    @Test
    void sidesAreThePlayers() {
        // Looking along +Z, the left hand is at +X
        Vec3 look = new Vec3(0, 0, 1);
        assertEquals(0, missile(new Vec3(0, -30, 90), Vec3.ZERO).bearing(AIRCRAFT, look), 1e-9);
        assertEquals(-90, missile(new Vec3(90, 0, 0), Vec3.ZERO).bearing(AIRCRAFT, look), 1e-9);
        assertEquals(90, missile(new Vec3(-90, 0, 0), Vec3.ZERO).bearing(AIRCRAFT, look), 1e-9);
        assertEquals(180, Math.abs(missile(new Vec3(0, 0, -90), Vec3.ZERO).bearing(AIRCRAFT, look)), 1e-9);
    }
}
