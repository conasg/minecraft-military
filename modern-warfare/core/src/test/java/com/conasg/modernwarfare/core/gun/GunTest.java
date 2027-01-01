package com.conasg.modernwarfare.core.gun;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleDamage;
import com.conasg.modernwarfare.core.vehicle.LauncherSpec;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.Wall;
import org.junit.jupiter.api.Test;

class GunTest {

    private static final GunKind RIFLE = GunKind.ASSAULT_RIFLE;
    private static final GunKind MARKSMAN = GunKind.MARKSMAN_RIFLE;
    private static final GunKind LAUNCHER = GunKind.ANTI_TANK_LAUNCHER;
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
        double slope = Math.tan(Math.toRadians(GunSetup.of(RIFLE).raise(0)));
        for (int at = 5; at <= 100; at += 5) {
            assertEquals(0, slope * at - RIFLE.round().drop(at), 0.1, "at " + at);
        }
    }

    @Test
    void threeShotsKillAZombieAndTwoInTheHead() {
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
        recoil.shot(GunSetup.of(RIFLE), 0.5, true, Support.STANDING);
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
                    recoil.shot(GunSetup.of(RIFLE), 0, true, Support.STANDING);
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
                recoil.shot(GunSetup.of(gun), 0, true, support);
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
        assertFalse(MACHINE_GUN.hasChoice());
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

    @Test
    void aMarksmanKillsWithOneToTheHeadOrTwoToTheBody() {
        double hurts = MARKSMAN.round().onBodies();
        assertTrue(hurts < 20 && hurts * 2 >= 20 && hurts * GunKind.HEAD >= 20);
        assertTrue(MARKSMAN.round().punch() >= 2 * Wall.of(2, true).thickness(), "through two planks");
        assertTrue(MARKSMAN.round().punch() < Wall.of(6, false).thickness(), "not through stone");
        assertTrue(MARKSMAN.round().isBullet() && MARKSMAN.round().isHandheld());
    }

    @Test
    void theMarksOfTheScopeAreTrue() {
        for (int at = 100; at <= 600; at += 100) {
            // Held so that the mark is on the target, the gun points this much higher than the target
            double raise = Math.toRadians(GunSetup.of(MARKSMAN).raise(0)) + MARKSMAN.holdOver(at);
            assertEquals(0, Math.tan(raise) * at - MARKSMAN.round().drop(at / Math.cos(raise)), 0.02, "at " + at);
        }
        assertEquals(0, MARKSMAN.holdOver(100), 1e-9);
        assertTrue(MARKSMAN.holdOver(400) * 400 > 1.5, "without the mark it would hit the ground before somebody at 400");
    }

    @Test
    void aMarksmanNeedsARestAtLongRange() {
        double hits = 0.3; // half as wide as a player
        double standing = Math.tan(Math.toRadians(GunSetup.of(MARKSMAN).wanders(Support.STANDING)));
        double crouched = Math.tan(Math.toRadians(GunSetup.of(MARKSMAN).wanders(Support.CROUCHED)));
        double rested = Math.tan(Math.toRadians(GunSetup.of(MARKSMAN).wanders(Support.RESTED) + MARKSMAN.spread(true, 0, Support.RESTED, false)));
        assertTrue(standing * 90 < hits && standing * 200 > hits);
        assertTrue(crouched * 200 < hits && crouched * 300 > hits);
        assertTrue(rested * 600 < hits);
        assertEquals(0, GunSetup.of(RIFLE).wanders(Support.STANDING), 1e-9);
    }

    @Test
    void theScopeWandersAroundThePointAimedAt() {
        Breath breath = new Breath();
        double up = 0;
        double right = 0;
        double most = 0;
        double sum = 0;
        int frames = 60 * 60;
        for (int i = 0; i < frames; i++) {
            Recoil.Turn turn = breath.after(1 / 60.0, 0.2);
            up += turn.up();
            right += turn.right();
            most = Math.max(most, Math.max(Math.abs(up), Math.abs(right)));
            sum += up;
        }
        assertTrue(most <= 0.2 && most > 0.14, "goes as far as " + most);
        assertEquals(0, sum / frames, 0.01);
        for (int i = 0; i < 180; i++) {
            Recoil.Turn turn = breath.after(1 / 60.0, 0);
            up += turn.up();
        }
        assertEquals(0, up, 1e-4, "and leaves the eye where it was");
    }

    @Test
    void aMarksmanRifleFiresOnceForEachPull() {
        Trigger trigger = new Trigger();
        int fired = 0;
        for (int tick = 0; tick < 40; tick++) {
            fired += trigger.tick(MARKSMAN, true, true, tick == 0, true) ? 1 : 0;
        }
        assertEquals(1, fired);
        assertEquals(4, GunSetup.of(MARKSMAN).settings());
        assertEquals(10, GunSetup.of(MARKSMAN).zoom(9), 1e-9);
        assertEquals(RIFLE.magnification(), GunSetup.of(RIFLE).zoom(3), 1e-9);
    }

    @Test
    void theLaunchersSightIsTrueAtEverySetting() {
        for (int setting = 0; setting < GunSetup.of(LAUNCHER).settings(); setting++) {
            double at = GunSetup.of(LAUNCHER).range(setting);
            double raise = Math.toRadians(GunSetup.of(LAUNCHER).raise(setting));
            assertEquals(0, Math.tan(raise) * at - LAUNCHER.round().drop(at / Math.cos(raise)), 0.02, "at " + at);
        }
        assertEquals(50, GunSetup.of(LAUNCHER).range(0), 1e-9);
        double wrong = Math.toRadians(GunSetup.of(LAUNCHER).raise(1) - GunSetup.of(LAUNCHER).raise(3)) * 200;
        assertTrue(wrong < -2, "set wrongly it falls short: " + wrong);
    }

    @Test
    void theBackBlastKillsCloseBehindAndIsHarmlessBesideTheTube() {
        assertTrue(BackBlast.hurts(2, 0) >= 20);
        assertTrue(BackBlast.hurts(5, 0) > 5 && BackBlast.hurts(5, 0) < 20);
        assertEquals(0, BackBlast.hurts(BackBlast.REACH, 0), 1e-9);
        assertEquals(0, BackBlast.hurts(-1, 0), 1e-9);
        assertEquals(0, BackBlast.hurts(1, 2), 1e-9);
    }

    @Test
    void theBackBlastNeedsRoom() {
        assertEquals(0, BackBlast.comesBack(4, 0.5), 1e-9);
        assertTrue(BackBlast.comesBack(0.5, 0.5) > 8);
        assertTrue(BackBlast.comesBack(4, 0) > 5, "in a closed room");
        assertTrue(BackBlast.comesBack(0, 0) < 20, "never kills somebody in good health");
    }

    // --- The rocket on armour ------------------------------------------------------------------

    private static int rockets(VehicleSpec target, double degrees) {
        VehicleDamage damage = new VehicleDamage(target);
        Vec3 way = LauncherSpec.direction(degrees, 0).scale(-1);
        int shots = 0;
        while (!damage.isWreck() && shots < 100) {
            damage.shell(way.scale(-12).add(0, 1.3, 0), way, ShellKind.ANTI_TANK_ROCKET);
            shots++;
        }
        return shots;
    }

    @Test
    void aRocketStopsAnythingButTheFrontOfATank() {
        assertEquals(1, rockets(Vehicles.UTILITY_TRUCK, 90));
        assertEquals(2, rockets(Vehicles.BRADLEY, 90), "the first knocks it out, and a second leaves only a wreck");
        assertTrue(rockets(Vehicles.LEOPARD, 0) > 30, "tank, front " + rockets(Vehicles.LEOPARD, 0));
        int side = rockets(Vehicles.LEOPARD, 90);
        assertTrue(side >= 2 && side <= 5, "tank, side " + side);
        int rear = rockets(Vehicles.LEOPARD, 180);
        assertTrue(rear >= 2 && rear <= 5, "tank, rear " + rear);
    }
}
