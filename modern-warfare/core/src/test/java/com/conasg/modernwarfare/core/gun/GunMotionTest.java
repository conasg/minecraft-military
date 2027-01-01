package com.conasg.modernwarfare.core.gun;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class GunMotionTest {

    private static final double[] STILL = new double[6];

    private static double end(GunKind gun, boolean empty) {
        return gun.reloadTicks(empty) / (double) gun.reloadTicks(false);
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
        for (GunKind gun : GunKind.values()) {
            GunMotion motion = GunMotion.of(gun);
            for (boolean empty : new boolean[] {false, true}) {
                double end = end(gun, empty);
                assertArrayEquals(STILL, motion.reload(0, empty), 1e-9);
                assertArrayEquals(STILL, motion.reload(end, empty), 1e-9);
                assertArrayEquals(motion.front(), motion.hand(0, empty), 1e-9);
                assertArrayEquals(motion.front(), motion.hand(end, empty), 1e-9);
                assertArrayEquals(motion.grip(0, false), motion.grip(end, empty), 1e-9);
                assertEquals(0, motion.cover(end), 1e-9);
            }
            assertArrayEquals(STILL, motion.draw().at(motion.draw().end()), 1e-9);
            assertArrayEquals(STILL, motion.inspect().at(motion.inspect().end()), 1e-9);
        }
    }

    @Test
    void theHandHoldsTheMagazineWhenItIsHeardToLeaveAndToGoHome() {
        for (GunKind gun : GunKind.values()) {
            if (gun.isThrownAway()) {
                continue;
            }
            GunMotion motion = GunMotion.of(gun);
            for (ReloadStep step : gun.locksOn() ? new ReloadStep[] {ReloadStep.IN} : new ReloadStep[] {ReloadStep.OUT, ReloadStep.IN}) {
                assertArrayEquals(motion.magazine(), motion.hand(step.share(gun), true), 1e-9);
                assertFalse(motion.isMagazineInHand(step.share(gun)));
            }
            assertTrue(motion.isMagazineInHand(0.45));
            assertTrue(gun.locksOn() ? motion.hand(0.38, false)[2] > 0.4 : motion.hand(0.42, false)[1] < -0.5, "the new one is fetched out of sight");
        }
    }

    @Test
    void aTubeComesOverTheShoulderAndNeverThroughTheLauncher() {
        for (GunKind gun : new GunKind[] {GunKind.JAVELIN, GunKind.STINGER}) {
            GunMotion motion = GunMotion.of(gun);
            assertTrue(motion.carried(0.37, true)[3] > 60, "upright on the back");
            for (int i = 370; i < 720; i++) {
                double[] at = motion.carried(i / 1000.0, true);
                assertTrue(at[0] >= -1e-9, "from the right");
                assertTrue(at[2] > 0.5 || at[1] >= -1e-9, "and never from below: " + gun + " at " + i);
            }
            assertArrayEquals(new double[4], motion.carried(ReloadStep.IN.share(gun), true), 1e-9);
        }
    }

    @Test
    void theCoverIsOpenWhileTheBoxIsChangedAndTheHandIsThereWhenItMoves() {
        GunMotion motion = GunMotion.of(GunKind.LIGHT_MACHINE_GUN);
        for (ReloadStep step : new ReloadStep[] {ReloadStep.OUT, ReloadStep.IN}) {
            assertEquals(102, motion.cover(step.share(GunKind.LIGHT_MACHINE_GUN)), 1e-9);
        }
        for (ReloadStep step : new ReloadStep[] {ReloadStep.OPEN, ReloadStep.CLOSE}) {
            assertEquals(0, motion.cover(step.share(GunKind.LIGHT_MACHINE_GUN)), 1e-9);
            assertTrue(motion.hand(step.share(GunKind.LIGHT_MACHINE_GUN), true)[1] > 0.1, "on top of the gun");
        }
        assertEquals(0, GunMotion.of(GunKind.ASSAULT_RIFLE).cover(0.5), 1e-9);
    }

    @Test
    void theGunTwistsWithAShotAndIsStillAgainSoon() {
        Recoil recoil = new Recoil();
        recoil.shot(GunSetup.of(GunKind.ASSAULT_RIFLE), 1, false, Support.STANDING);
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
