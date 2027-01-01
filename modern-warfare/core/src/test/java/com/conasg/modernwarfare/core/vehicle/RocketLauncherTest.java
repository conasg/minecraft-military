package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.ballistic.BallisticMissile;
import com.conasg.modernwarfare.core.ballistic.BallisticConfig;
import com.conasg.modernwarfare.core.ballistic.BallisticSolver;
import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RocketLauncherTest {

    private static final LauncherSpec SPEC = Vehicles.LARS.launcher().orElseThrow();
    /** As the rocket in MlrsBlockEntity. */
    private static final BallisticConfig ROCKET = BallisticConfig.builder()
            .boostAccel(105).burnTime(2.0).ejectSpeed(25).railLaunch(true)
            .dragCoeff(0.00003).minLoftDeg(6).maxLoftDeg(44)
            .hitRadius(4).maxFlightTime(45).reentryHandoff(60).build();

    private static RocketLauncher launcher(int rockets) {
        RocketLauncher l = new RocketLauncher(SPEC, Vehicles.LARS.hull());
        for (int i = 0; i < rockets; i++) {
            l.setLoaded(i, true);
        }
        return l;
    }

    private static void run(RocketLauncher l, int ticks) {
        for (int i = 0; i < ticks; i++) {
            l.tick(0, 0, false);
        }
    }

    private static RocketLauncher ready(int rockets, double turn, double raise) {
        RocketLauncher l = launcher(rockets);
        l.setJacks(true);
        l.layOn(turn, raise);
        run(l, 600);
        return l;
    }

    @Test
    void hasTwoPacksOfEighteenThatDoNotOverlap() {
        assertEquals(36, SPEC.tubes().size());
        assertEquals(18, SPEC.tubes().stream().filter(t -> t.x() > 0).count());
        for (int i = 0; i < 36; i++) {
            for (int j = 0; j < i; j++) {
                assertTrue(SPEC.tubes().get(i).distance(SPEC.tubes().get(j)) > 0.16);
            }
        }
    }

    @Test
    void laysOnAnAimAndStopsThere() {
        for (double turn : new double[] {170, -170, 5, -90}) {
            RocketLauncher l = ready(1, turn, 40);
            assertEquals(turn, l.turn(), 0.06);
            assertEquals(40, l.raise(), 0.06);
            assertFalse(l.isBusy());
        }
        RocketLauncher across = ready(1, 170, 10);
        across.layOn(-170, 10);
        run(across, 60);
        assertTrue(Math.abs(across.turn()) > 165, "took the long way round: " + across.turn());
    }

    @Test
    void emptiesItselfInEighteenSecondsAlternatingSides() {
        RocketLauncher l = ready(36, 0, 40);
        l.fire(36);
        Set<Integer> fired = new HashSet<>();
        int last = -1;
        int ticks = 0;
        while (l.isFiring() && ticks < 1000) {
            int tube = l.tick(0, 0, false);
            ticks++;
            if (tube >= 0) {
                assertTrue(fired.add(tube));
                assertTrue(last < 0 || SPEC.tubes().get(tube).x() * SPEC.tubes().get(last).x() < 0, "same side twice");
                last = tube;
            }
        }
        assertEquals(36, fired.size());
        assertEquals(18, ticks / 20.0, 0.6);
        assertEquals(0, l.rockets());
    }

    @Test
    void refusesUntilItIsSafe() {
        RocketLauncher l = launcher(0);
        assertEquals(RocketLauncher.Snag.EMPTY, l.snag(false));
        l.setLoaded(7, true);
        assertEquals(RocketLauncher.Snag.JACKS_UP, l.snag(false));
        l.setJacks(true);
        run(l, 60);
        assertEquals(RocketLauncher.Snag.HITS_TRUCK, l.snag(false), "level, over its own cab");
        l.fire(1);
        run(l, 5);
        assertEquals(1, l.rockets());
        l.layOn(0, 30);
        l.tick(0, 0, false);
        assertEquals(RocketLauncher.Snag.MOVING, l.snag(false));
        run(l, 400);
        assertEquals(RocketLauncher.Snag.NONE, l.snag(false));
        assertEquals(RocketLauncher.Snag.BROKEN, l.snag(true));
        // Level is fine out over the back
        assertEquals(RocketLauncher.Snag.NONE, ready(1, 180, 2).snag(false));
    }

    @Test
    void clearsTheCabWithEveryTubeWhenRaisedAFairWay() {
        for (int tube = 0; tube < 36; tube++) {
            RocketLauncher l = launcher(0);
            l.setLoaded(tube, true);
            l.setJacks(true);
            l.layOn(0, 18);
            run(l, 300);
            assertEquals(RocketLauncher.Snag.NONE, l.snag(false), "tube " + tube);
        }
    }

    @Test
    void remembersEverything() {
        RocketLauncher l = ready(20, -123.4, 31.2);
        RocketLauncher copy = launcher(0);
        copy.unpack(l.packed());
        assertEquals(l.packed(), copy.packed());
        assertEquals(20, copy.rockets());
        assertEquals(-123.4, copy.turn(), 0.01);
    }

    @Test
    void picksTheTubeBeingLookedAt() {
        RocketLauncher l = launcher(0);
        Vec3 mouth = SPEC.mouth(9, 0, 0);
        assertEquals(9, l.tubeLookedAt(mouth.add(0, 0, 3), new Vec3(0, 0, -1), false));
        Vec3 back = mouth.add(0, 0, -SPEC.tubeLength());
        assertEquals(9, l.tubeLookedAt(back.add(0, 0, -2), new Vec3(0, 0, 1), false));
        assertEquals(-1, l.tubeLookedAt(mouth, new Vec3(0, 0, -1), true));
    }

    @Test
    void aimsTrueFromALeaningTruck() {
        Quat lean = VehicleState.facing(37).times(Quat.aroundAxis(new Vec3(0, 0, 1), 0.09))
                .times(Quat.aroundAxis(new Vec3(1, 0, 0), -0.05));
        VehicleState truck = VehicleState.parked(new Vec3(100, 64, -40), lean);
        for (Vec3 target : new Vec3[] {new Vec3(900, 70, 300), new Vec3(-300, 60, -500), new Vec3(100, 90, 1900)}) {
            FireMission plan = FireMission.plan(truck, SPEC, target, ROCKET).orElseThrow();
            RocketLauncher l = ready(1, plan.turn(), plan.raise());
            assertTrue(l.canReach(plan.raise()));
            Vec3 way = truck.rotation().rotate(LauncherSpec.direction(l.turn(), l.raise()));
            Vec3 from = truck.toWorld(FireMission.middle(SPEC, l.turn(), l.raise()));
            Vec3 lands = BallisticSolver.fly(from, Math.asin(way.y()), Math.atan2(way.x(), way.z()), target.y(), ROCKET)
                    .orElseThrow().impact();
            assertTrue(lands.horizontalDistance(target) < 8, "missed by " + lands.horizontalDistance(target));
        }
    }

    @Test
    void refusesTargetsOutOfRange() {
        VehicleState truck = VehicleState.parked(new Vec3(0, 64, 0), Quat.IDENTITY);
        assertTrue(FireMission.plan(truck, SPEC, new Vec3(0, 64, 100), ROCKET).isEmpty());
        assertTrue(FireMission.plan(truck, SPEC, new Vec3(0, 64, 3000), ROCKET).isEmpty());
        assertTrue(FireMission.plan(truck, SPEC, new Vec3(0, 64, 400), ROCKET).isPresent());
        assertTrue(FireMission.plan(truck, SPEC, new Vec3(0, 64, 2200), ROCKET).isPresent());
    }

    @Test
    void scattersAroundTheAimButStaysWithinTheRing() {
        VehicleState truck = VehicleState.parked(new Vec3(0, 64, 0), Quat.IDENTITY);
        Random random = new Random(5);
        for (double range : new double[] {500, 1200, 2100}) {
            Vec3 target = new Vec3(range, 64, 0);
            FireMission plan = FireMission.plan(truck, SPEC, target, ROCKET).orElseThrow();
            Vec3 way = LauncherSpec.direction(plan.turn(), plan.raise());
            Vec3 from = FireMission.middle(SPEC, plan.turn(), plan.raise()).add(truck.position());
            double sum = 0;
            for (int i = 0; i < 60; i++) {
                double off = FireMission.shoot(from, way, 64, ROCKET, random).aim().horizontalDistance(target);
                assertTrue(off < plan.scatter() * 1.35, off + " blocks off at " + range);
                sum += off / 60;
            }
            assertTrue(sum > plan.scatter() * 0.45, "too neat at " + range + ": " + sum);
        }
    }

    /** Each kind goes by itself, and a launcher that only has one kind is set to that. */
    @Test
    void firesOnlyTheChosenKind() {
        RocketLauncher l = ready(0, 0, 30);
        l.load(3, Filling.MINES);
        assertEquals(Filling.MINES, l.chosen(), "nothing else is loaded");
        l.load(0, Filling.INCENDIARY);
        l.load(5, Filling.MINES);
        assertEquals(Filling.MINES, l.chosen());
        assertEquals(2, l.rockets(Filling.MINES));
        assertEquals(3, l.nextTube());
        RocketLauncher copy = launcher(0);
        copy.unpack(l.packed());
        assertEquals(l.packed(), copy.packed());
        assertEquals(Filling.INCENDIARY, copy.filling(0));
        l.fire(36);
        run(l, 60);
        assertEquals(1, l.rockets(), "the incendiary one stays");
        assertEquals(RocketLauncher.Snag.EMPTY, l.snag(false));
        l.change();
        assertEquals(Filling.EXPLOSIVE, l.chosen());
        l.change();
        assertEquals(Filling.INCENDIARY, l.chosen());
        assertEquals(RocketLauncher.Snag.NONE, l.snag(false));
        // A world from before there were others
        copy.unpack(l.packed().subList(0, 7));
        assertEquals(1, copy.rockets());
    }

    /** They are aimed at a point above the target, and go off there. */
    @Test
    void rocketsThatOpenInTheAirOpenOverTheTarget() {
        VehicleState truck = VehicleState.parked(new Vec3(0, 64, 0), Quat.IDENTITY);
        for (Filling kind : new Filling[] {Filling.INCENDIARY, Filling.MINES}) {
            double high = kind.rocket().fuzeHeight();
            for (double range : new double[] {280, 450, 1000, 2100}) {
                Vec3 target = new Vec3(range, 64, 0);
                FireMission plan = FireMission.planSteep(truck, SPEC, target.add(0, high, 0), ROCKET, 265).orElseThrow();
                Vec3 way = LauncherSpec.direction(plan.turn(), plan.raise());
                Vec3 from = FireMission.middle(SPEC, plan.turn(), plan.raise()).add(truck.position());
                Random random = new Random(9);
                for (int i = 0; i < 20; i++) {
                    FireMission.Shot shot = FireMission.shoot(from, way, 64 + high, FireMission.burn(from, way, target.add(0, high, 0), ROCKET), random);
                    BallisticMissile rocket = new BallisticMissile(shot.rocket(), kind.rocket(), (x, z) -> 64, shot.aim(), shot.loft(), shot.bearing(), from);
                    while (rocket.status() == FlightStatus.FLYING) {
                        rocket.step(BallisticSolver.DT);
                    }
                    Vec3 burst = rocket.impactPoint();
                    assertEquals(high, burst.y() - 64, 8, kind + " height at " + range);
                    assertTrue(burst.horizontalDistance(target) < plan.scatter() * 1.35 + 8, kind + " off by " + burst.horizontalDistance(target) + " at " + range);
                }
            }
        }
    }
}
