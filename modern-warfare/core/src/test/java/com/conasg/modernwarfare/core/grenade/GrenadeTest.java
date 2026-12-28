package com.conasg.modernwarfare.core.grenade;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** How far grenades go, and what a flashbang does. */
class GrenadeTest {

    private static final Vec3 GROUND = new Vec3(0, 1, 0);

    /** Thrown from eye height over flat ground. @return x where it first lands, x where it stops, and the tick it stops at */
    private static double[] thrown(int heldTicks, double degreesUp) {
        double speed = Throw.speed(heldTicks);
        Vec3 v = new Vec3(speed * Math.cos(Math.toRadians(degreesUp)), speed * Math.sin(Math.toRadians(degreesUp)), 0);
        Vec3 at = new Vec3(0, 1.6, 0);
        double lands = -1;
        for (int tick = 1; tick < 400; tick++) {
            v = Throw.fall(v, false);
            at = at.add(v);
            if (at.y() <= 0) {
                lands = lands < 0 ? at.x() : lands;
                at = at.withY(0);
                v = Throw.bounce(v, GROUND);
                if (v.length() < 1e-9) {
                    return new double[]{lands, at.x(), tick};
                }
            }
        }
        throw new AssertionError("it never stops");
    }

    @Test
    void aFullThrowGoesAsFarAsARealOne() {
        double far = thrown(Throw.FULL_TICKS, 35)[0];
        assertTrue(far > 22 && far < 36, "landed after " + far);
        double near = thrown(Throw.LEAST_TICKS, 10)[0];
        assertTrue(near > 2.5 && near < 7, "landed after " + near);
    }

    @Test
    void holdingLongerThrowsFarther() {
        double last = 0;
        for (int held = Throw.LEAST_TICKS; held <= Throw.FULL_TICKS; held++) {
            double lands = thrown(held, 20)[0];
            assertTrue(lands > last, held + " ticks: " + lands);
            last = lands;
        }
        assertEquals(Throw.speed(Throw.FULL_TICKS), Throw.speed(500));
        assertFalse(Throw.isReady(2));
    }

    @Test
    void itRollsALittleAndStops() {
        double[] full = thrown(Throw.FULL_TICKS, 20);
        double rolled = full[1] - full[0];
        assertTrue(rolled > 1.5 && rolled < 10, "rolled " + rolled);
        assertTrue(full[2] < 140, "still at tick " + full[2]);
    }

    @Test
    void itComesBackOffAWall() {
        Vec3 back = Throw.bounce(new Vec3(1, 0.1, 0.2), new Vec3(-1, 0, 0));
        assertTrue(back.x() < -0.2 && back.x() > -0.6);
        assertTrue(back.z() > 0 && back.z() < 0.2);
        Vec3 away = new Vec3(-1, 0, 0);
        assertEquals(away, Throw.bounce(away, new Vec3(-1, 0, 0)), "it is leaving already");
    }

    @Test
    void aFlashbangIsWorstUpCloseAndLookingAtIt() {
        Dazzle worst = Dazzle.of(3, 1, true);
        assertEquals(1, worst.strength(), 1e-9);
        assertTrue(worst.blind() >= 100 && worst.stuns() >= 120);
        Dazzle turned = Dazzle.of(3, -1, true);
        assertTrue(turned.blind() < worst.blind() / 2 && turned.blind() > 10, "turning away helps: " + turned.blind());
        assertEquals(worst.ringing(), turned.ringing(), "but not the ears");
        Dazzle walled = Dazzle.of(3, 1, false);
        assertEquals(0, walled.blind());
        assertTrue(walled.ringing() > 0 && walled.ringing() < worst.ringing() / 2);
        assertEquals(Dazzle.NONE, Dazzle.of(40, 1, true));
        assertTrue(Dazzle.of(15, 1, true).blind() < worst.blind());
    }
}
