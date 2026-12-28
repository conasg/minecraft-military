package com.conasg.modernwarfare.core.mortar;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MortarTest {

    @Test
    void theSteeperTheNearer() {
        for (int d = MortarArc.NEAREST; d < MortarArc.FURTHEST; d += 20) {
            assertTrue(MortarArc.loft(d) > MortarArc.loft(d + 20));
            assertTrue(MortarArc.at(d).speed() < MortarArc.at(d + 20).speed());
        }
        assertTrue(Math.toDegrees(MortarArc.loft(MortarArc.FURTHEST)) > 45, "always steep");
        assertTrue(MortarArc.at(MortarArc.NEAREST).seconds() > 5, "time to run, even close by");
        assertTrue(MortarArc.at(MortarArc.FURTHEST).seconds() < 15);
    }

    @Test
    void onLevelGroundTheNumberIsTrue() {
        for (int d = MortarArc.NEAREST; d <= MortarArc.FURTHEST; d += 40) {
            assertEquals(d, MortarArc.landsAt(d, 0), 1.0);
        }
    }

    @Test
    void aHillNeedsMoreOnTheSightAndAValleyLess() {
        assertTrue(MortarArc.landsAt(300, 20) < 292);
        assertTrue(MortarArc.landsAt(300, -20) > 308);
        for (double up : new double[] {-30, 0, 25}) {
            double dial = MortarArc.dialFor(300, up).orElseThrow();
            assertEquals(300, MortarArc.landsAt(dial, up), 0.1);
        }
        assertTrue(MortarArc.dialFor(20, 0).isEmpty());
        assertTrue(MortarArc.dialFor(700, 0).isEmpty());
        assertTrue(MortarArc.dialFor(60, 200).isEmpty(), "far too high for a weak charge");
    }

    @Test
    void theWheelsAreFineAtFirstAndQuickerWhenHeld() {
        MortarLay lay = new MortarLay(0, 0, 200, 0);
        lay.crank(1, 1);
        assertTrue(Math.toDegrees(lay.turned()) < 0.1 && lay.distance() - 200 < 0.3, "a tap is a small step");
        lay.crank(0, 0);
        for (int i = 0; i < 100; i++) {
            lay.crank(1, -1);
        }
        assertTrue(Math.toDegrees(lay.turned()) > 20 && lay.distance() < 110, lay.turned() + " " + lay.distance());
        for (int i = 0; i < 400; i++) {
            lay.crank(1, 1);
        }
        assertEquals(MortarLay.TURNS, lay.turned(), 1e-9);
        assertEquals(MortarArc.FURTHEST, lay.distance(), 1e-9);
    }

    @Test
    void leftIsLeft() {
        // Facing +Z, left is +X
        MortarLay lay = new MortarLay(0, 0, 200, 0);
        lay.crank(1, 0);
        assertTrue(MortarArc.muzzle(lay.heading(), 200).x() > 0);
        assertTrue(MortarLay.toTurn(0, Math.atan2(5, 50)) > 0);
        assertEquals(Math.toRadians(-20), MortarLay.toTurn(Math.toRadians(-170), Math.toRadians(170)), 1e-9);
        assertTrue(MortarLay.reaches(Math.toRadians(170), Math.toRadians(-170)));
        assertFalse(MortarLay.reaches(0, Math.toRadians(50)));
    }

    @Test
    void theFirstRoundsShakeItUntilThePlateHasDugIn() {
        Random random = new Random(4);
        MortarLay lay = new MortarLay(0, 0, 300, 0);
        for (int i = 0; i < 3; i++) {
            assertFalse(lay.isFirm(true));
            double turned = lay.turned();
            double distance = lay.distance();
            lay.shake(true, random);
            assertTrue(Math.abs(lay.turned() - turned) > Math.toRadians(0.1) && Math.abs(lay.distance() - distance) > 1);
            assertTrue(Math.abs(lay.turned() - turned) < Math.toRadians(2) && Math.abs(lay.distance() - distance) < 14);
        }
        assertTrue(lay.isFirm(true));
        double turned = lay.turned();
        lay.shake(true, random);
        assertEquals(turned, lay.turned(), 0);
        lay.shake(false, random);
        assertTrue(Math.abs(lay.turned() - turned) > 0, "on stone it never stops");
    }

    @Test
    void oneRoundAtATime() {
        MortarRound round = new MortarRound();
        assertTrue(round.drop());
        assertFalse(round.drop());
        int fired = 0;
        int ticks = 0;
        while (round.isBusy()) {
            ticks++;
            if (round.tick()) {
                assertEquals(MortarRound.FALLS, ticks);
                fired++;
            }
        }
        assertEquals(1, fired);
        assertTrue(round.drop());
        assertEquals(0, MortarRound.depth(MortarRound.HELD), 0);
        assertEquals(1, MortarRound.depth(MortarRound.FALLS), 0);
    }

    @Test
    void whatTheSpotterCalls() {
        Vec3 mortar = new Vec3(100, 64, 100);
        Vec3 target = new Vec3(100, 64, 300);
        assertEquals(new Landing(true, -20, -10), Landing.from(mortar, target, new Vec3(89, 70, 281)));
        assertEquals(new Landing(true, 3, 4), Landing.from(mortar, target, new Vec3(104, 64, 303)));
        assertEquals(new Landing(false, 185, 5), Landing.from(mortar, 0, new Vec3(105, 64, 286)));
    }

    @Test
    void spottingIsAJob() {
        Vec3 eye = new Vec3(0, 65, 0);
        Vec3 hit = new Vec3(0, 64, 200);
        Vec3 there = new Vec3(0, 0, 1);
        assertTrue(Spotter.sees(eye, there, hit, (a, b) -> true));
        assertFalse(Spotter.sees(eye, there.scale(-1), hit, (a, b) -> true), "looking away");
        assertFalse(Spotter.sees(eye, there, hit, (a, b) -> false), "behind a hill");
        assertTrue(Spotter.sees(eye, there, hit, (a, b) -> b.y() > 68), "the smoke rises over a low wall");
        assertFalse(Spotter.sees(eye, there, new Vec3(0, 64, 500), (a, b) -> true), "too far");
    }
}
