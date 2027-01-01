package com.conasg.modernwarfare.core.vehicle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;
import java.util.List;
import org.junit.jupiter.api.Test;

class TurretTest {

    private static final TurretSpec BRADLEY = Vehicles.BRADLEY.turret().orElseThrow();
    private static final double TICK = 0.05;

    private static double off(Turret turret, Quat vehicle, Vec3 wanted) {
        return Math.toDegrees(Math.acos(Math.min(1, vehicle.rotate(turret.direction()).dot(wanted.normalize()))));
    }

    @Test
    void turnsTheShortWayRoundAtItsOwnSpeed() {
        Turret turret = new Turret(BRADLEY);
        turret.set(170, 0);
        Vec3 wanted = LauncherSpec.direction(-170, 0);
        turret.step(Quat.IDENTITY, wanted);
        assertEquals(173, turret.turn(), 1e-6);
        for (int i = 0; i < 6; i++) {
            turret.step(Quat.IDENTITY, wanted);
        }
        assertEquals(-170, turret.turn(), 1e-6);
    }

    @Test
    void staysOnTargetWhileTheVehicleSwervesAndPitches() {
        Turret turret = new Turret(BRADLEY);
        Vec3 wanted = new Vec3(0.3, 0.08, 1).normalize();
        double worst = 0;
        for (int tick = 0; tick < 400; tick++) {
            double t = tick * TICK;
            Quat vehicle = VehicleState.facing(25 * Math.sin(t * 0.9))
                    .times(Quat.aroundAxis(new Vec3(1, 0, 0), Math.toRadians(5 * Math.sin(t * 2.5))))
                    .times(Quat.aroundAxis(new Vec3(0, 0, 1), Math.toRadians(4 * Math.sin(t * 1.7))));
            turret.step(vehicle, wanted);
            if (tick > 20) {
                worst = Math.max(worst, off(turret, vehicle, wanted));
            }
        }
        assertTrue(worst < 0.4, "off by " + worst);
    }

    @Test
    void theGunStopsAtTheRoofAndTheSky() {
        Turret turret = new Turret(BRADLEY);
        for (int i = 0; i < 100; i++) {
            turret.step(Quat.IDENTITY, new Vec3(0, -1, 1));
        }
        assertEquals(-9, turret.raise(), 1e-9);
        for (int i = 0; i < 100; i++) {
            turret.step(Quat.IDENTITY, new Vec3(0, -1, -1));
        }
        assertEquals(-6, turret.raise(), 1e-9);
        for (int i = 0; i < 100; i++) {
            turret.step(Quat.IDENTITY, new Vec3(0, 5, 1));
        }
        assertEquals(59, turret.raise(), 1e-9);
    }

    @Test
    void theBarrelNeverTouchesTheHull() {
        Vec3 ring = BRADLEY.ring();
        for (int turn = -180; turn < 180; turn += 5) {
            double raise = BRADLEY.lowestAt(turn);
            Vec3 pivot = ring.add(TurretSpec.turned(BRADLEY.trunnion(), turn));
            Vec3 muzzle = BRADLEY.muzzleAt(turn, raise);
            for (double along = 0; along <= 1; along += 0.02) {
                Vec3 at = pivot.lerp(muzzle, along);
                for (Box hull : Vehicles.BRADLEY.hull().subList(0, 2)) {
                    assertFalse(hull.contains(at), "at " + turn + " degrees, " + at);
                }
            }
        }
    }

    @Test
    void theCrewTurnWithIt() {
        Vec3 gunner = Vehicles.BRADLEY.seats().get(1).eyes();
        Vec3 turned = BRADLEY.swing(gunner, 90);
        assertEquals(gunner.sub(BRADLEY.ring()).length(), turned.sub(BRADLEY.ring()).length(), 1e-9);
        assertEquals(gunner.y(), turned.y(), 1e-9);
        assertTrue(BRADLEY.carries(1) && BRADLEY.carries(2) && !BRADLEY.carries(0) && !BRADLEY.carries(5));
    }

    @Test
    void theAimAllowsForTheFall() {
        for (ShellKind kind : ShellKind.values()) {
            if (kind.isDropped()) {
                continue; // no gun fires these
            }
            double raise = kind.raiseFor(200, 15);
            Vec3 at = Vec3.ZERO;
            Vec3 v = new Vec3(0, Math.sin(raise), Math.cos(raise)).scale(kind.speed());
            while (at.z() < 200) {
                double dt = Math.min(0.001, (200 - at.z()) / v.z() + 1e-9);
                at = at.add(v.scale(dt)).add(0, -ShellKind.GRAVITY * dt * dt / 2, 0);
                v = v.add(0, -ShellKind.GRAVITY * dt, 0);
            }
            assertEquals(15, at.y(), 0.01, kind.name());
        }
    }

    @Test
    void firesTwoHundredAMinuteUntilTheRackIsEmpty() {
        Cannon gun = new Cannon(BRADLEY);
        assertFalse(gun.tick(true), "nothing is loaded");
        gun.setRounds(ShellKind.EXPLOSIVE, 1000);
        assertEquals(225, gun.rounds(ShellKind.EXPLOSIVE));
        int fired = 0;
        for (int i = 0; i < 1200; i++) {
            fired += gun.tick(true) ? 1 : 0;
        }
        assertEquals(200, fired);
        gun.choose(ShellKind.ARMOUR_PIERCING);
        for (int i = 0; i < 40; i++) {
            assertFalse(gun.tick(true), "that rack is empty");
        }
        gun.setRounds(ShellKind.ARMOUR_PIERCING, 5);
        gun.choose(ShellKind.EXPLOSIVE);
        assertFalse(gun.tick(true), "changing over takes a moment");
        Cannon copy = new Cannon(BRADLEY);
        copy.unpack(gun.packed());
        assertEquals(gun.packed(), copy.packed());
    }

    @Test
    void wallsStopWhatTheyShould() {
        Wall glass = Wall.of(0.3, true);
        Wall planks = Wall.of(2, true);
        Wall stone = Wall.of(6, false);
        Wall earth = Wall.of(0.6, false);
        Wall bunker = Wall.of(65, false);
        double punch = ShellKind.ARMOUR_PIERCING.punch();
        assertTrue(glass.toughness() == 0 && glass.thickness() == 0);
        assertTrue(punch >= 2 * planks.thickness() && punch >= stone.thickness() && punch < 2 * stone.thickness());
        assertTrue(punch < earth.thickness() && punch < bunker.thickness());
        assertTrue(planks.toughness() <= ShellKind.EXPLOSIVE.wear(), "one burst makes a hole in planks");
        assertTrue(bunker.toughness() > 3 * stone.toughness());
        assertTrue(Double.isInfinite(Wall.of(1e7, false).toughness()), "nothing breaks bedrock");
    }

    /** How many shells into the side it takes to make a wreck of it. */
    private static int shots(VehicleSpec spec, ShellKind kind) {
        VehicleDamage damage = new VehicleDamage(spec);
        int shots = 0;
        while (!damage.isWreck() && shots < 1000) {
            damage.shell(new Vec3(10, 1.3, -1.2), new Vec3(-1, 0, 0), kind);
            shots++;
        }
        return shots;
    }

    /** How many armour-piercing shells a Bradley takes from this way round, counted from its nose, with the turret turned. */
    private static int from(double degrees, double height, double turret) {
        VehicleDamage damage = new VehicleDamage(Vehicles.BRADLEY);
        damage.setTurretTurn(turret);
        Vec3 way = LauncherSpec.direction(degrees, 0).scale(-1);
        int shots = 0;
        while (!damage.isWreck() && shots < 1000) {
            damage.shell(way.scale(-10).add(0, height, 0), way, ShellKind.ARMOUR_PIERCING);
            shots++;
        }
        return shots;
    }

    @Test
    void theFrontOfABradleyIsTough() {
        int front = from(0, 1.2, 0);
        int side = from(90, 1.4, 0);
        int rear = from(180, 1.4, 0);
        assertTrue(front >= 40 && front <= 60, "front " + front);
        assertTrue(side >= 12 && side <= 20, "side " + side);
        assertTrue(rear >= 10 && rear < side, "rear " + rear);
        assertTrue(from(20, 1.2, 0) > front, "turning the nose a little aside helps");
        assertTrue(from(45, 1.2, 0) < front, "but too far shows them the side");
        assertTrue(from(60, 1.4, 0) > side, "a shot from the side is weaker at a slant");
        assertEquals(from(90, 1.4, 0), from(-90, 1.4, 0));
    }

    @Test
    void theTurretsArmourTurnsWithIt() {
        assertTrue(from(90, 2.4, 0) < from(90, 2.4, 90) / 2, "facing the enemy, " + from(90, 2.4, 0) + " " + from(90, 2.4, 90));
    }

    @Test
    void aBlastHurtsLessThroughThickSteel() {
        double[] left = new double[3];
        Vec3[] places = {new Vec3(0, 1.1, 5), new Vec3(3.35, 1.3, 0), new Vec3(-0.2, 4.6, 0)};
        for (int i = 0; i < 3; i++) {
            VehicleDamage damage = new VehicleDamage(Vehicles.BRADLEY);
            damage.blast(places[i], d -> 1000 / (1 + d));
            left[i] = damage.health();
        }
        assertTrue(left[0] > left[1] && left[1] > left[2] && left[2] > 0.4, left[0] + " " + left[1] + " " + left[2]);
        VehicleDamage truck = new VehicleDamage(Vehicles.UTILITY_TRUCK);
        truck.blast(new Vec3(0, 1.1, 5), d -> 1000 / (1 + d));
        assertTrue(truck.health() < left[2]);
    }

    @Test
    void aTruckDiesInAMomentAndABradleyDoesNot() {
        int truck = shots(Vehicles.UTILITY_TRUCK, ShellKind.ARMOUR_PIERCING);
        int bradley = shots(Vehicles.BRADLEY, ShellKind.ARMOUR_PIERCING);
        int scratched = shots(Vehicles.BRADLEY, ShellKind.EXPLOSIVE);
        assertTrue(truck >= 4 && truck <= 10, "truck " + truck);
        assertTrue(bradley >= 12 && bradley <= 20, "Bradley " + bradley);
        assertTrue(scratched > 3 * bradley, "explosive shells are for softer things, " + scratched);
    }

    @Test
    void bulletsWearATruckDownAndOnlyRattleOnABradley() {
        int truck = shots(Vehicles.UTILITY_TRUCK, ShellKind.BULLET);
        assertTrue(truck >= 80 && truck <= 250, "truck " + truck);
        assertEquals(1000, shots(Vehicles.BRADLEY, ShellKind.BULLET));
    }

    /** Hard cores stop a lorry sooner than ordinary bullets, and never get into anything armoured. */
    @Test
    void piercingRoundsAreForLorriesNotForArmour() {
        int ordinary = shots(Vehicles.UTILITY_TRUCK, ShellKind.MARKSMAN_ROUND);
        int piercing = shots(Vehicles.UTILITY_TRUCK, ShellKind.PIERCING_ROUND);
        assertTrue(piercing * 2 <= ordinary && piercing > 20, piercing + " against " + ordinary);
        for (VehicleSpec armoured : List.of(Vehicles.BRADLEY, Vehicles.PZH, Vehicles.GEPARD, Vehicles.LEOPARD)) {
            Armour armour = armoured.fittings().armour().orElseThrow();
            assertTrue(ShellKind.PIERCING_ROUND.pierces() < Math.min(armour.top(), Math.min(armour.rear(), armour.side())), armoured.id());
            assertEquals(1000, shots(armoured, ShellKind.PIERCING_ROUND), armoured.id());
        }
    }

    /** A pillager has 24 health. The best armour still lets a fifth of a blow through, and enchantments a third of that. */
    @Test
    void aDirectHitIsAlwaysDeadly() {
        for (ShellKind kind : new ShellKind[] {ShellKind.ARMOUR_PIERCING, ShellKind.EXPLOSIVE}) {
            assertTrue(kind.onBodies() * 0.8 * 0.36 > 20, kind.name());
        }
        assertTrue(ShellKind.EXPLOSIVE.splash(0.2) >= 24, "a burst at their feet does it too");
        assertTrue(ShellKind.EXPLOSIVE.splash(1.5) < 20, "a near miss leaves a healthy player alive");
        assertTrue(ShellKind.BULLET.onBodies() * 3 >= 24 && ShellKind.BULLET.onBodies() * 2 < 20, "three bullets");
    }

    @Test
    void theMachineGunFiresFasterFromItsOwnBelt() {
        Cannon gun = new Cannon(BRADLEY);
        gun.setRounds(ShellKind.BULLET, 800);
        gun.setRounds(ShellKind.EXPLOSIVE, 225);
        int bullets = 0;
        int shells = 0;
        for (int i = 0; i < 400; i++) {
            bullets += gun.tickBeside(true) ? 1 : 0;
            shells += gun.tick(true) ? 1 : 0;
        }
        assertEquals(250, bullets, 1, "750 a minute");
        assertEquals(67, shells, 1, "and the cannon fires at the same time");
        gun.choose(ShellKind.BULLET);
        assertEquals(ShellKind.EXPLOSIVE, gun.chosen(), "the cannon cannot be fed bullets");
    }

    @Test
    void theMachineGunSitsBesideTheCannon() {
        for (int turn = -180; turn < 180; turn += 45) {
            Vec3 way = LauncherSpec.direction(turn, 20);
            Vec3 between = BRADLEY.portAt(turn, 20).sub(BRADLEY.muzzleAt(turn, 20));
            double aside = between.sub(way.scale(between.dot(way))).length();
            assertEquals(Math.hypot(0.17, 0.04), aside, 1e-9);
        }
    }

    @Test
    void theDriverMovesToTheGunnersSeatFirst() {
        VehicleSpec bradley = Vehicles.BRADLEY;
        assertEquals(1, bradley.seatAfter(0, seat -> true));
        assertEquals(0, bradley.seatAfter(1, seat -> true), "and straight back");
        assertEquals(8, bradley.seatAfter(0, seat -> seat != 1), "unless somebody has it");
        assertEquals(-1, bradley.seatAfter(0, seat -> false));
        for (VehicleSpec spec : new VehicleSpec[] {Vehicles.LARS, Vehicles.HIMARS}) {
            assertEquals(spec.launcher().orElseThrow().gunner(), spec.seatAfter(0, seat -> true), spec.id());
        }
    }

    @Test
    void splintersBreakGlassAndTyres() {
        VehicleSpec truck = Vehicles.UTILITY_TRUCK;
        for (int i = 0; i < truck.parts().size(); i++) {
            PartSpec part = truck.parts().get(i);
            VehicleDamage damage = new VehicleDamage(truck);
            damage.splinters(part.box().middle());
            boolean soft = part.kind() == PartSpec.Kind.WINDOW || part.kind() == PartSpec.Kind.WHEEL;
            assertEquals(soft, damage.isBroken(i), part.id());
        }
    }
}
