package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArmsTest {

    private static final ArmsSpec ARMS = Vehicles.APACHE.arms().orElseThrow();
    private static final double TICK = 0.05;

    @Test
    void aPilotAloneHasEverything() {
        assertEquals(List.of(ShellKind.CHAIN_GUN, ShellKind.ROCKET, ShellKind.HUNTER), ARMS.choices(0, false));
        assertFalse(ARMS.choices(0, true).contains(ShellKind.CHAIN_GUN), "the gunner has the gun");
        assertTrue(ARMS.choices(1, true).contains(ShellKind.CHAIN_GUN));
        for (ShellKind kind : ARMS.kinds()) {
            assertTrue(ARMS.choices(0, true).contains(kind) || ARMS.choices(1, true).contains(kind), "nobody has the " + kind);
            assertTrue(ARMS.room(kind) > 0);
        }
        assertEquals(ShellKind.ROCKET, ArmsSpec.after(ShellKind.CHAIN_GUN, ARMS.choices(0, true)), "one that is taken away gives the first left");
        assertEquals(ARMS.room(ShellKind.HUNTER), ARMS.rails().get(ShellKind.HUNTER).places().size());
    }

    @Test
    void theGunStaysOnItsMarkWhileTheMachineMoves() {
        GunMount gun = new GunMount(ARMS.gun().orElseThrow());
        Vec3 mark = LauncherSpec.direction(-50, -20);
        for (int i = 0; i < 100; i++) {
            Quat lies = Quat.aroundAxis(Vec3.UP, Math.sin(i * 0.05) * 0.6).times(Quat.aroundAxis(new Vec3(1, 0, 0), 0.2 * Math.sin(i * 0.08)));
            gun.step(lies, mark, false);
            if (i > 20) {
                assertTrue(gun.off(lies, mark) < 0.1, "off by " + gun.off(lies, mark));
            }
        }
    }

    @Test
    void theGunNeverPointsBackAtTheRotorOrTheTail() {
        GunMount gun = new GunMount(ARMS.gun().orElseThrow());
        for (int i = 0; i < 400; i++) {
            gun.step(Quat.IDENTITY, LauncherSpec.direction(i * 3, 80 - i), i < 200);
            assertTrue(Math.abs(gun.turn()) <= ARMS.gun().orElseThrow().sideways() && gun.raise() <= ARMS.gun().orElseThrow().highest());
            if (i < 200) {
                assertTrue(ARMS.gun().orElseThrow().muzzleAt(gun.turn(), gun.raise()).y() > 0.3, "the barrel is in the ground");
            }
        }
    }

    @Test
    void weaponsRunOutAndWait() {
        AirArms arms = new AirArms(ARMS);
        assertFalse(arms.fire(ShellKind.ROCKET), "it comes empty");
        arms.setRounds(ShellKind.ROCKET, 1000);
        arms.setRounds(ShellKind.HUNTER, 2);
        assertEquals(38, arms.rounds(ShellKind.ROCKET));
        int pod = arms.nextPod();
        assertTrue(arms.fire(ShellKind.ROCKET));
        assertTrue(arms.nextPod() != pod, "they take turns");
        assertFalse(arms.fire(ShellKind.ROCKET), "too soon");
        assertTrue(arms.fire(ShellKind.HUNTER), "one weapon does not wait for another");
        int gone = 0;
        for (int i = 0; i < 200; i++) {
            arms.tick();
            gone += arms.fire(ShellKind.ROCKET) ? 1 : 0;
        }
        assertEquals(37, gone);
        AirArms copy = new AirArms(ARMS);
        copy.unpack(arms.packed());
        assertEquals(arms.packed(), copy.packed());
        assertEquals(arms.size(), arms.packed().size());
    }

    /** Holding the trigger with rockets chosen swings the machine round, without rocking to and fro. */
    @Test
    void theNoseComesRoundToTheMark() {
        for (double speed : new double[] {0, 15, 30}) {
            VehicleBody body = new VehicleBody(Vehicles.APACHE, new VehicleState(new Vec3(0, 60, 0), VehicleState.facing(0),
                    new Vec3(0, 0, speed), Vec3.ZERO, 0, 0));
            body.setRotorSpeed(1);
            Vec3 mark = LauncherSpec.direction(speed > 0 ? 25 : 70, -8); // at speed you fly toward it first
            double settled = 0;
            for (int i = 0; i < 120; i++) {
                NoseAim aim = NoseAim.at(body.state().rotation(), mark);
                body.turnRotor(true);
                body.tick(new DriverInput(speed > 0 ? 1 : 0, aim.steer(Vehicles.APACHE.rotor().orElseThrow(), body.state().velocity().horizontalLength()), true, 0, 0), Ground.of(List.of()));
                if (Math.abs(aim.turn()) > ARMS.pods().orElseThrow().aside()) {
                    settled = (i + 1) * TICK;
                }
            }
            assertTrue(settled < 3.5, "at " + speed + " it took " + settled + " s");
        }
    }

    /** @return how near it came */
    private static double hunt(Vec3 from, Vec3 way, Vec3 target, Vec3 moving, boolean climbs) {
        HunterFlight missile = new HunterFlight(from, way, Vec3.ZERO);
        double nearest = Double.POSITIVE_INFINITY;
        Vec3 at = target;
        for (int i = 0; i < 260 && nearest > 1; i++) {
            Vec3 before = missile.position();
            missile.step(at, moving, climbs);
            Vec3 step = missile.position().sub(before);
            double share = Vec3.clamp(at.sub(before).dot(step) / step.lengthSq(), 0, 1);
            nearest = Math.min(nearest, before.add(step.scale(share)).distance(at));
            at = at.add(moving.scale(TICK));
        }
        return nearest;
    }

    @Test
    void missilesFindTheirTarget() {
        for (double range : new double[] {45, 80, 150, 250, 390}) {
            for (double aside : new double[] {0, 20, 45}) {
                Vec3 target = new Vec3(Math.sin(Math.toRadians(aside)) * range, 1, Math.cos(Math.toRadians(aside)) * range);
                if (range < 80 && aside > 20) {
                    continue; // too near to turn that far
                }
                Vec3 from = new Vec3(0, 30, 0);
                assertTrue(hunt(from, new Vec3(0, 0, 1), target, Vec3.ZERO, true) < 1.5, "missed at " + range + ", " + aside + " degrees off");
                assertTrue(hunt(from, new Vec3(0, 0, 1), target, new Vec3(14, 0, 0), true) < 1.5, "missed a truck at " + range + ", " + aside);
            }
        }
        assertTrue(hunt(new Vec3(0, 30, 0), new Vec3(0, 0, 1), new Vec3(20, 60, 200), new Vec3(-40, 0, 0), false) < 2.5, "missed a helicopter");
    }

    @Test
    void missilesComeOverWalls() {
        HunterFlight missile = new HunterFlight(new Vec3(0, 4, 0), new Vec3(0, 0, 1), Vec3.ZERO);
        Vec3 target = new Vec3(0, 1, 200);
        while (missile.position().z() < 170) {
            missile.step(target, Vec3.ZERO, true);
            assertTrue(missile.position().y() > 2);
        }
        assertTrue(missile.position().y() > 12, "only " + missile.position().y() + " high, thirty blocks short of the target");
    }

    /** How near a missile that is fooled this far away still comes to its target. */
    private static double fooledMiss(Vec3 from, double fooledAt, Vec3 decoy) {
        Vec3 aircraft = new Vec3(0, 100, 0);
        HunterFlight missile = new HunterFlight(aircraft.add(from), from.scale(-1).normalize(), Vec3.ZERO);
        Vec3 spot = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (int i = 0; i < 200; i++) {
            if (spot == null && missile.position().distance(aircraft) < fooledAt) {
                spot = missile.swerve(aircraft, aircraft.add(decoy));
            }
            Vec3 before = missile.position();
            missile.step(spot == null ? aircraft : spot, Vec3.ZERO, false);
            Vec3 step = missile.position().sub(before);
            double share = Vec3.clamp(aircraft.sub(before).dot(step) / step.lengthSq(), 0, 1);
            nearest = Math.min(nearest, before.add(step.scale(share)).distance(aircraft));
        }
        return nearest;
    }

    @Test
    void aFooledMissileSwervesPastFromAnySide() {
        for (Vec3 from : new Vec3[] {new Vec3(0, 0, 200), new Vec3(150, 40, 0), new Vec3(0, -90, 60), new Vec3(0, -120, 0), new Vec3(-90, 90, 90)}) {
            for (Vec3 decoy : new Vec3[] {new Vec3(0, 0, 0), new Vec3(6, -3, -5), new Vec3(-6, -12, -20)}) {
                double miss = fooledMiss(from, 45, decoy);
                assertTrue(miss > 12, "from " + from + " with a decoy at " + decoy + " it missed by " + miss);
            }
        }
        assertTrue(fooledMiss(new Vec3(0, 0, 200), 0, Vec3.ZERO) < 1, "without one it hits");
    }
}
