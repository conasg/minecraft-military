package com.conasg.modernwarfare.core.stance;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiveTest {

    private static final double WALK = 0.216;
    private static final double RUN = 0.2806;
    private static final double SNEAK = 0.065;

    /** Flies one the way the game moves players: how far, how high, and for how many ticks. */
    private static double[] fly(double speed) {
        Dive dive = Dive.from(0, speed);
        double v = dive.z();
        double up = dive.up();
        double far = 0;
        double high = 0;
        double highest = 0;
        int ticks = 0;
        do {
            far += v;
            high += up;
            highest = Math.max(highest, high);
            v *= 0.91;
            up = (up - 0.08) * 0.98;
            ticks++;
        } while (high > 0);
        v /= 0.91;
        while (Dive.slides(v) > 0) {
            v *= Dive.slides(v);
            far += v;
            ticks++;
        }
        return new double[] {far, highest, ticks};
    }

    @Test
    void aRunCarriesFartherThanAWalk() {
        double[] run = fly(RUN);
        double[] walk = fly(WALK);
        assertTrue(run[0] > 2.3 && run[0] < 3.5, "run " + run[0]);
        assertTrue(walk[0] > 1.5 && walk[0] < run[0] - 0.4, "walk " + walk[0]);
        assertTrue(run[1] > 0.2 && run[1] < 0.5, "low, not " + run[1]);
        assertTrue(run[2] >= 9 && run[2] <= 18, "ticks " + run[2]);
    }

    /** It takes half a second to get up again, so nobody gets anywhere faster by diving. */
    @Test
    void divingIsNoFasterThanRunning() {
        double[] run = fly(RUN);
        assertTrue(run[0] / (run[2] + 9) < RUN * 0.6);
    }

    @Test
    void onlyOutOfAWalkOrARun() {
        assertTrue(Dive.fits(WALK, WALK) && Dive.fits(RUN, RUN));
        assertTrue(Dive.fits(WALK, 0), "to the side");
        assertFalse(Dive.fits(WALK, -WALK), "backwards");
        assertFalse(Dive.fits(SNEAK, SNEAK) || Dive.fits(0, 0));
    }

    @Test
    void itGoesWhereTheyWent() {
        Dive dive = Dive.from(-0.12, 0.2);
        assertEquals(-0.12 / 0.2, dive.x() / dive.z(), 1e-9);
        assertTrue(Math.hypot(Dive.from(3, 0).x(), 0) <= 0.6, "a speed potion does not make anybody fly");
    }

    @Test
    void theViewComesBackUp() {
        double before = 0;
        for (int i = 0; i <= 200; i++) {
            double now = Dive.nod(i / 10.0);
            assertTrue(Math.abs(now - before) < 0.2, "no jerk at " + i);
            before = now;
        }
        assertEquals(0, before);
    }
}
