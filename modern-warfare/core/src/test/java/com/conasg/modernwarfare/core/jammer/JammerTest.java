package com.conasg.modernwarfare.core.jammer;

import com.conasg.modernwarfare.core.comms.RfAttenuation;
import com.conasg.modernwarfare.core.gun.GunKind;
import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JammerTest {

    private static final Vec3 AHEAD = new Vec3(0, 0, 1);

    private static double at(double away, double off) {
        double a = Math.toRadians(off);
        return JammerBeam.strength(Vec3.ZERO, AHEAD, new Vec3(Math.sin(a) * away, 0, Math.cos(a) * away));
    }

    private static int ticksToBreak(double strength, double resistance) {
        LinkStrain link = new LinkStrain();
        for (int i = 1; i <= 100_000; i++) {
            link.feel(strength, resistance);
            link.tick();
            if (link.isBroken()) {
                return i;
            }
        }
        return Integer.MAX_VALUE;
    }

    @Test
    void itReachesOnlyWhatItPointsAt() {
        assertEquals(1, at(60, 0), 1e-9);
        assertEquals(1, at(60, 4.5), 1e-9, "no need to aim exactly");
        assertTrue(at(60, 9) > 0.2 && at(60, 9) < 0.8, "weaker toward the edge");
        assertEquals(0, at(60, 13), 1e-9);
        assertEquals(0, at(3, 180), 1e-9, "nothing comes out behind");
    }

    @Test
    void itGetsWeakerFarAwayAndThenEnds() {
        assertEquals(1, at(JammerBeam.STRONG, 0), 1e-9);
        assertTrue(at(175, 0) < 0.7 && at(175, 0) > at(240, 0));
        assertTrue(at(249, 0) > 0.2);
        assertEquals(0, at(251, 0), 1e-9);
    }

    @Test
    void anOrdinaryDroneIsLostAfterThreeSecondsAndAHardenedOneHoldsOutFarLonger() {
        assertEquals(60, ticksToBreak(1, 0), 1);
        assertTrue(ticksToBreak(at(240, 0), 0) > 160, "far away it takes patience");
        assertEquals(400, ticksToBreak(1, 0.85), 5);
        double battery = GunKind.DRONE_JAMMER.magazine() * (double) GunKind.JAMMER_TICKS;
        assertTrue(ticksToBreak(1, 1 - 0.15 * 0.3) > battery, "hardened and on a satellite: not with one battery");
    }

    @Test
    void thePictureBreaksUpLongBeforeTheLinkDoes() {
        LinkStrain link = new LinkStrain();
        for (int i = 0; i < 25; i++) {
            link.feel(1, 0);
            link.tick();
        }
        assertTrue(link.interference() > 0.55, "the picture is bad already: " + link.interference());
        assertTrue(1 - link.interference() > RfAttenuation.SQUELCH_CUTOFF);
        assertFalse(link.isBroken());
        for (int i = 0; i < LinkStrain.RECOVERS_IN; i++) {
            link.tick();
        }
        assertTrue(link.isOver(), "whoever gets out of the beam gets it all back");
        assertEquals(0, link.interference(), 1e-9);
    }

    @Test
    void aBrokenLinkTakesAWhileToComeBack() {
        LinkStrain link = new LinkStrain();
        for (int i = 0; i < 61; i++) {
            link.feel(1, 0);
            link.tick();
        }
        assertTrue(link.isBroken());
        assertEquals(1, link.interference(), 1e-9);
        int quiet = 0;
        while (link.isBroken()) {
            link.tick();
            quiet++;
        }
        assertEquals(LinkStrain.RECOVERS_IN / 2.0, quiet, 2);
    }

    @Test
    void twoJammersAreFasterThanOne() {
        LinkStrain link = new LinkStrain();
        int ticks = 0;
        while (!link.isBroken()) {
            link.feel(1, 0);
            link.feel(1, 0);
            link.tick();
            ticks++;
        }
        assertEquals(30, ticks, 1);
    }
}
