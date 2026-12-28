package com.conasg.modernwarfare.core.gun;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class GunMotionTest {

    private static final double[] STILL = new double[6];

    private static double end(boolean empty) {
        return GunKind.ASSAULT_RIFLE.reloadTicks(empty) / (double) GunKind.ASSAULT_RIFLE.reloadTicks(false);
    }

    @Test
    void aTrackPassesThroughItsPosesAndNeverBeyondThem() {
        Track track = new Track(new double[] {0, 0}, new double[] {1, 2}, new double[] {1.5, 2}, new double[] {3, -1});
        assertEquals(2, track.at(1)[0], 1e-9);
        assertEquals(2, track.at(1.25)[0], 1e-9);
        assertEquals(-1, track.at(9)[0], 1e-9);
        for (int i = 0; i <= 300; i++) {
            double at = track.at(i / 100.0)[0];
            assertTrue(at <= 2 + 1e-9 && at >= -1 - 1e-9);
        }
    }

    @Test
    void everyMovementEndsWithTheGunBackInPlace() {
        for (boolean empty : new boolean[] {false, true}) {
            assertArrayEquals(STILL, GunMotion.reload(0, empty), 1e-9);
            assertArrayEquals(STILL, GunMotion.reload(end(empty), empty), 1e-9);
            assertArrayEquals(GunMotion.front(), GunMotion.hand(0, empty), 1e-9);
            assertArrayEquals(GunMotion.front(), GunMotion.hand(end(empty), empty), 1e-9);
        }
        assertArrayEquals(STILL, GunMotion.DRAW.at(GunMotion.DRAW.end()), 1e-9);
        assertArrayEquals(STILL, GunMotion.INSPECT.at(GunMotion.INSPECT.end()), 1e-9);
    }

    @Test
    void theHandHoldsTheMagazineWhenItIsHeardToLeaveAndToGoHome() {
        for (ReloadStep step : new ReloadStep[] {ReloadStep.OUT, ReloadStep.IN}) {
            assertArrayEquals(GunMotion.magazine(), GunMotion.hand(step.share(), true), 1e-9);
            assertFalse(GunMotion.isMagazineInHand(step.share()));
        }
        assertTrue(GunMotion.isMagazineInHand(0.45));
        assertTrue(GunMotion.hand(0.42, false)[1] < -0.5, "the old one is swapped for the new one out of sight");
    }

    @Test
    void theGunTwistsWithAShotAndIsStillAgainSoon() {
        Recoil recoil = new Recoil();
        recoil.shot(GunKind.ASSAULT_RIFLE, 1, false, false);
        double most = 0;
        for (int i = 0; i < 60; i++) {
            recoil.after(1 / 60.0);
            most = Math.max(most, Math.abs(recoil.twist()));
        }
        assertTrue(most > 0.4 && most < 1.2, "twists by " + most);
        assertEquals(0, recoil.twist(), 0.01);
    }

    @Test
    void aGunSinksOnLandingAndLeansIntoASidestep() {
        GunSway sway = new GunSway();
        for (int i = 0; i < 6; i++) {
            sway.tick(0.2, 0.2, -0.1 * i, false);
        }
        assertTrue(sway.lean(1) > 0.7);
        double deepest = 0;
        for (int i = 0; i < 40; i++) {
            sway.tick(0, 0, 0, true);
            deepest = Math.max(deepest, sway.sink(1));
        }
        assertTrue(deepest > 0.2, "sinks by " + deepest);
        assertEquals(0, sway.sink(1), 0.02);
        assertEquals(0, sway.lean(1), 0.02);
    }
}
