package com.conasg.modernwarfare.core.gun;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.Wall;
import org.junit.jupiter.api.Test;

class GunTest {

    private static final GunKind RIFLE = GunKind.ASSAULT_RIFLE;
    private static final GunKind MACHINE_GUN = GunKind.LIGHT_MACHINE_GUN;

    /** @return how wide a bullet may go at this distance, in blocks */
    private static double strays(boolean aimed, double speed, double distance) {
        return Math.tan(Math.toRadians(RIFLE.spread(aimed, speed, Support.STANDING, false))) * distance;
    }

    @Test
    void aimedAndStillItHitsAManAtAHundredBlocksAndFromTheHipItDoesNot() {
        assertTrue(strays(true, 0, 100) < 0.3, "half as wide as a player");
        assertTrue(strays(true, 4.3, 100) > 0.6, "walking spoils it");
        assertTrue(strays(false, 0, 8) < 0.45, "from the hip it is good across a room");
        assertTrue(strays(false, 0, 30) > 0.9, "but not across a street");
        assertTrue(RIFLE.spread(true, 0, Support.CROUCHED, false) < RIFLE.spread(true, 0, Support.STANDING, false));
        assertTrue(RIFLE.spread(true, 0, Support.STANDING, true) > 2);
    }

    @Test
    void theSightIsTrueUpToAHundredBlocks() {
        double slope = Math.tan(Math.toRadians(RIFLE.raise()));
        for (int at = 5; at <= 100; at += 5) {
            assertEquals(0, slope * at - RIFLE.round().drop(at), 0.1, "at " + at);
        }
    }

    @Test
    void threeShotsKillAPlayerWithoutArmourAndTwoInTheHead() {
        double hurts = RIFLE.round().onBodies();
        assertTrue(hurts * 3 >= 20 && hurts * 2 < 20);
        assertTrue(hurts * GunKind.HEAD * 2 >= 24, "a pillager too");
    }

    @Test
    void goesThroughOnePlankAndNoStone() {
        assertTrue(RIFLE.round().punch() >= Wall.of(2, true).thickness());
        assertTrue(RIFLE.round().punch() < 2 * Wall.of(2, true).thickness());
        assertTrue(RIFLE.round().punch() < Wall.of(6, false).thickness());
        assertTrue(RIFLE.round().isBullet() && ShellKind.BULLET.isBullet() && !ShellKind.EXPLOSIVE.isBullet());
    }

    @Test
    void firesTenASecondWhileHeldAndOnceForEachPullOtherwise() {
        Trigger trigger = new Trigger();
        int fired = 0;
        for (int i = 0; i < 20; i++) {
            fired += trigger.tick(RIFLE, true, true, i == 0, true) ? 1 : 0;
        }
        assertEquals(10, fired);
        trigger = new Trigger();
        fired = 0;
        for (int i = 0; i < 20; i++) {
            fired += trigger.tick(RIFLE, false, true, i == 0, true) ? 1 : 0;
        }
        assertEquals(1, fired);
    }

    @Test
    void aQuickSecondPullIsNotLost() {
        Trigger trigger = new Trigger();
        assertTrue(trigger.tick(RIFLE, false, true, true, true));
        assertFalse(trigger.tick(RIFLE, false, true, true, true), "too soon");
        assertTrue(trigger.tick(RIFLE, false, false, false, true), "but it comes");
        assertFalse(trigger.tick(RIFLE, false, false, false, true));
        assertFalse(trigger.tick(RIFLE, false, false, true, false), "empty");
    }

    @Test
    void aHitchOnTheLineIsForgivenButNotAFasterGun() {
        RateLimit limit = new RateLimit();
        int allowed = 0;
        for (int i = 0; i < 5; i++) {
            allowed += limit.allows(100, RIFLE) ? 1 : 0;
        }
        assertEquals(5, allowed, "half a second's worth at once");
        limit = new RateLimit();
        allowed = 0;
        for (int tick = 0; tick < 200; tick++) {
            allowed += limit.allows(tick, RIFLE) ? 1 : 0;
        }
        assertTrue(allowed <= 106, "a game that fires every tick got " + allowed);
    }

    @Test
    void theEyeRisesAtOnceAndSinksPartOfTheWayBack() {
        Recoil recoil = new Recoil();
        recoil.shot(RIFLE, 0.5, true, Support.STANDING);
        double up = 0;
        double most = 0;
        double right = 0;
        for (int frame = 0; frame < 120; frame++) {
            Recoil.Turn turn = recoil.after(1.0 / 60);
            up += turn.up();
            right += turn.right();
            most = Math.max(most, up);
        }
        assertTrue(most > 0.5 * RIFLE.kick() && most < RIFLE.kick());
        assertEquals(0.4 * RIFLE.kick(), up, 0.01);
        assertEquals(0.5 * RIFLE.sway(), right, 0.01);
        assertEquals(0, recoil.shove(), 1e-6);
    }

    @Test
    void theFrameRateDoesNotChangeTheKick() {
        double[] ends = new double[2];
        int[] rates = {30, 240};
        for (int k = 0; k < rates.length; k++) {
            Recoil recoil = new Recoil();
            for (int frame = 0; frame < rates[k]; frame++) {
                if (frame % (rates[k] / 10) == 0) {
                    recoil.shot(RIFLE, 0, true, Support.STANDING);
                }
                ends[k] += recoil.after(1.0 / rates[k]).up();
            }
        }
        assertEquals(ends[0], ends[1], 0.05);
        assertTrue(ends[0] > 2 && ends[0] < 4.5, "ten shots lift it by " + ends[0]);
    }

    @Test
    void aReloadIsHeardStepByStep() {
        int full = 0;
        int empty = 0;
        for (int tick = 0; tick <= RIFLE.reloadTicks(true); tick++) {
            full += tick <= RIFLE.reloadTicks(false) && RIFLE.stepAt(tick, false) != null ? 1 : 0;
            empty += RIFLE.stepAt(tick, true) != null ? 1 : 0;
        }
        assertEquals(2, full);
        assertEquals(3, empty);
        assertNull(RIFLE.stepAt(0, true));
    }

    /** How far a burst of two seconds lifts the eye of somebody who does not hold it down. */
    private static double climbs(GunKind gun, Support support) {
        Recoil recoil = new Recoil();
        Trigger trigger = new Trigger();
        double up = 0;
        for (int tick = 0; tick < 40; tick++) {
            if (trigger.tick(gun, true, true, tick == 0, true)) {
                recoil.shot(gun, 0, true, support);
            }
            up += recoil.after(0.05).up();
        }
        return up;
    }

    @Test
    void aMachineGunIsWildStandingAndSteadyOnARest() {
        assertTrue(climbs(MACHINE_GUN, Support.STANDING) > 1.8 * climbs(RIFLE, Support.STANDING));
        assertTrue(climbs(MACHINE_GUN, Support.CROUCHED) < climbs(RIFLE, Support.STANDING));
        assertTrue(climbs(MACHINE_GUN, Support.RESTED) < 2.5, "on a rest it climbs by " + climbs(MACHINE_GUN, Support.RESTED));
        double rested = Math.tan(Math.toRadians(MACHINE_GUN.spread(true, 0, Support.RESTED, false))) * 200;
        assertTrue(rested < 0.3, "hits somebody at 200 blocks: strays by " + rested);
        assertTrue(MACHINE_GUN.spread(true, 0, Support.STANDING, false) > 2 * RIFLE.spread(true, 0, Support.STANDING, false));
    }

    @Test
    void aMachineGunFiresEightHundredAMinuteInEvenTurns() {
        Trigger trigger = new Trigger();
        RateLimit limit = new RateLimit();
        int fired = 0;
        int last = -1;
        for (int tick = 0; tick < 600; tick++) {
            if (trigger.tick(MACHINE_GUN, true, true, tick == 0, true)) {
                assertTrue(last < 0 || tick - last <= 2);
                assertTrue(limit.allows(tick, MACHINE_GUN), "the server agrees");
                last = tick;
                fired++;
            }
        }
        assertEquals(400, fired, 1);
        assertTrue(MACHINE_GUN.soundsAsOne() && !RIFLE.soundsAsOne());
        assertFalse(MACHINE_GUN.hasSingle());
    }

    @Test
    void aBeltTakesFourStepsAndAFifthWhenEmpty() {
        int full = 0;
        int empty = 0;
        for (int tick = 0; tick <= MACHINE_GUN.reloadTicks(true); tick++) {
            full += tick <= MACHINE_GUN.reloadTicks(false) && MACHINE_GUN.stepAt(tick, false) != null ? 1 : 0;
            empty += MACHINE_GUN.stepAt(tick, true) != null ? 1 : 0;
        }
        assertEquals(4, full);
        assertEquals(5, empty);
    }
}
