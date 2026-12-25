package com.conasg.modernwarfare.core.vehicle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.function.DoubleFunction;

class TowTest {

    private static final TurretSpec TURRET = Vehicles.BRADLEY.turret().orElseThrow();
    private static final TowSpec TOW = TURRET.tow().orElseThrow();
    private static final double TICK = 0.05;

    private static TowFlight launch() {
        return new TowFlight(TOW.mouthAt(TURRET, 0, 0, 0), new Vec3(0, 0, 1));
    }

    /** Flies at something that moves, with a gunner who keeps the cross on it, and says how near it passes. */
    private static double miss(DoubleFunction<Vec3> target, double shaking) {
        Vec3 eye = TURRET.sightAt(0);
        TowFlight missile = launch();
        Random hands = new Random(3);
        for (int tick = 0; tick < 200; tick++) {
            Vec3 at = target.apply(tick * TICK);
            Vec3 look = at.sub(eye).normalize().add(new Vec3(hands.nextGaussian(), hands.nextGaussian(), 0).scale(shaking)).normalize();
            Vec3 before = missile.position();
            missile.step(eye, look);
            Vec3 went = missile.position().sub(before);
            double along = at.sub(before).dot(went) / went.dot(went);
            if (along <= 1) {
                return before.add(went.scale(Math.max(0, along))).sub(at).length();
            }
        }
        return Double.POSITIVE_INFINITY;
    }

    @Test
    void goesWhereTheCrossIs() {
        for (double range : new double[] {25, 40, 80, 150, 250, 380}) {
            for (double height : new double[] {-1, 1, 20}) {
                double miss = miss(t -> new Vec3(4, height, range), 0.0002);
                assertTrue(miss < 0.35, "misses by " + miss + " at " + range + ", " + height + " up");
            }
        }
    }

    @Test
    void followsATruckAcrossAndRoundACorner() {
        double across = miss(t -> new Vec3(-20 + 14 * t, 1, 150), 0.0003);
        assertTrue(across < 0.7, "misses one driving across by " + across);
        double corner = miss(t -> t < 1.2 ? new Vec3(14 * t, 1, 200) : new Vec3(16.8, 1, 200 + 14 * (t - 1.2)), 0.0003);
        assertTrue(corner < 0.7, "misses one turning off by " + corner);
    }

    @Test
    void takesAFewSecondsToGetThere() {
        Vec3 eye = TURRET.sightAt(0);
        TowFlight missile = launch();
        int ticks = 0;
        double fastest = 0;
        while (missile.position().z() < 300) {
            missile.step(eye, new Vec3(0, 0, 1));
            fastest = Math.max(fastest, missile.velocity().length());
            ticks++;
        }
        assertEquals(TowFlight.FASTEST, fastest, 1);
        assertEquals(3.4, ticks * TICK, 0.4);
        assertTrue(missile.isSteered());
    }

    @Test
    void neverDipsIntoLevelGroundOnTheWay() {
        Vec3 eye = TURRET.sightAt(0);
        TowFlight missile = launch();
        Vec3 look = new Vec3(0, 1, 120).sub(eye).normalize();
        while (missile.position().z() < 118) {
            missile.step(eye, look);
            assertTrue(missile.position().y() > 0.9, "down to " + missile.position());
        }
    }

    @Test
    void fallsOnceTheWireIsCut() {
        TowFlight missile = launch();
        Vec3 eye = TURRET.sightAt(0);
        for (int i = 0; i < 30; i++) {
            missile.step(eye, new Vec3(0, 0, 1));
        }
        double height = missile.position().y();
        missile.cutWire();
        for (int i = 0; i < 40; i++) {
            missile.step(eye, new Vec3(0, 0.3, 1).normalize());
        }
        assertTrue(missile.position().y() < height - 10, "from " + height + " to " + missile.position().y());
    }

    @Test
    void theWireRunsOutAndSnapsIfTheSightSwingsAway() {
        Vec3 eye = TURRET.sightAt(0);
        TowFlight missile = launch();
        while (missile.isSteered() && missile.position().z() < 1000) {
            missile.step(eye, new Vec3(0, 0, 1));
        }
        assertEquals(TowFlight.WIRE, missile.position().z(), 10);

        missile = launch();
        for (int i = 0; i < 20; i++) {
            missile.step(eye, new Vec3(0, 0, 1));
        }
        assertTrue(missile.isSteered());
        missile.step(eye, LauncherSpec.direction(40, 0));
        assertFalse(missile.isSteered());
    }

    @Test
    void isHarmlessCloseBy() {
        TowFlight missile = launch();
        double start = missile.position().z();
        while (!missile.isArmed()) {
            missile.step(TURRET.sightAt(0), new Vec3(0, 0, 1));
        }
        assertEquals(TowFlight.ARMS_AFTER, missile.position().z() - start, 5);
    }

    @Test
    void theLauncherSwingsOutClearOfTheTurretAndHull() {
        // Its tubes lie one above the other when folded, and side by side when out
        assertEquals(TOW.folded(0).x(), TOW.folded(1).x(), 1e-9);
        assertEquals(0.24, Math.abs(TOW.folded(0).y() - TOW.folded(1).y()), 1e-9);
        for (int turn = -180; turn < 180; turn += 10) {
            for (double raise = TURRET.lowestAt(turn); raise <= TURRET.highest(); raise += 5) {
                for (int tube = 0; tube < 2; tube++) {
                    Vec3 mouth = TOW.mouthAt(TURRET, tube, turn, raise);
                    Vec3 way = LauncherSpec.direction(turn, TOW.tip(raise));
                    for (double back = 0; back < 1.35; back += 0.05) {
                        Vec3 at = mouth.sub(way.scale(back));
                        assertTrue(Vehicles.BRADLEY.hull().subList(0, 2).stream().allMatch(b -> b.distance(at) > 0.1),
                                turn + " round, " + raise + " up, " + at);
                    }
                }
            }
        }
    }

    @Test
    void waitsUntilItIsOutAndStill() {
        TowLauncher launcher = new TowLauncher(TOW);
        assertEquals(TowLauncher.Snag.EMPTY, launcher.snag(0, false, 0));
        assertEquals(TowLauncher.Snag.SWINGING, launcher.snag(2, false, 0));
        for (int i = 0; i < TOW.swingTicks(); i++) {
            assertEquals(TowLauncher.Snag.SWINGING, launcher.snag(2, false, 0));
            launcher.tick(true);
        }
        assertEquals(TowLauncher.Snag.NONE, launcher.snag(2, false, 0));
        assertEquals(TowLauncher.Snag.MOVING, launcher.snag(2, false, -2));
        assertEquals(TowLauncher.Snag.FLYING, launcher.snag(1, true, 0));
        launcher.tick(false);
        assertEquals(TowLauncher.Snag.SWINGING, launcher.snag(2, false, 0));
    }

    @Test
    void oneKnocksOutABradleyFromAnySideAndWrecksATruck() {
        for (int way = 0; way < 4; way++) {
            VehicleDamage damage = new VehicleDamage(Vehicles.BRADLEY);
            Vec3 toward = LauncherSpec.direction(90 * way, 0);
            damage.shell(new Vec3(0, 1.3, 0).sub(toward.scale(8)), toward, ShellKind.MISSILE);
            assertTrue(damage.condition() == VehicleDamage.Condition.DISABLED || damage.isWreck(), way + " leaves " + damage.health());
            assertTrue(damage.isBurning());
        }
        VehicleDamage truck = new VehicleDamage(Vehicles.UTILITY_TRUCK);
        truck.shell(new Vec3(8, 1.2, 0), new Vec3(-1, 0, 0), ShellKind.MISSILE);
        assertTrue(truck.isWreck(), "leaves " + truck.health());
    }
}
