package com.conasg.modernwarfare.core.strike;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.strike.StrikePilot.Hands;
import com.conasg.modernwarfare.core.survey.SurveyPilot;
import com.conasg.modernwarfare.core.vehicle.Box;
import com.conasg.modernwarfare.core.vehicle.FuelTank;
import com.conasg.modernwarfare.core.vehicle.Ground;
import com.conasg.modernwarfare.core.vehicle.VehicleBody;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Whole flights of the strike drone with keys held as somebody at a screen would, and with nobody there. */
class StrikePilotTest {

    private static final Hands FAST = new Hands(0, 0, true);
    private static final Hands SLOW = new Hands(0, 0, false);

    private static final class Flight {
        final StrikePilot pilot = new StrikePilot(Vehicles.TB2);
        final VehicleBody body = new VehicleBody(Vehicles.TB2, VehicleState.parked(new Vec3(0, 0.02, 0), VehicleState.facing(0)));
        final FuelTank fuel = new FuelTank(Vehicles.TB2);
        final SurveyPilot.Land land;
        double lowest = 1000;
        double hardest;
        double steepest;

        Flight(SurveyPilot.Land land) {
            this.land = land;
            fuel.set(Vehicles.TB2.fuel().litres());
        }

        Ground ground() {
            List<Box> boxes = new ArrayList<>();
            Vec3 p = body.state().position();
            for (int x = (int) Math.floor(p.x()) - 7; x <= p.x() + 7; x++) {
                for (int z = (int) Math.floor(p.z()) - 7; z <= p.z() + 7; z++) {
                    double h = land.height(x + 0.5, z + 0.5);
                    if (p.y() < h + 7) {
                        boxes.add(new Box(x, h - 3, z, x + 1, h, z + 1));
                    }
                }
            }
            return Ground.of(boxes);
        }

        void tick(Hands hands) {
            VehicleState now = body.state();
            double falls = now.velocity().y();
            boolean grounded = body.wheelsDown() > 0;
            boolean runs = !fuel.isEmpty() && (hands != null || pilot.isAway());
            body.turnRotor(runs);
            body.tick(pilot.fly(now, land, hands, fuel.litres(), grounded), ground());
            if (runs) {
                fuel.burn(now.velocity().length(), body.state().throttle());
            }
            if (!grounded && body.wheelsDown() > 0) {
                hardest = Math.max(hardest, -falls);
            }
            double above = above();
            if (pilot.phase() == StrikePilot.Phase.HOLDING || pilot.phase() == StrikePilot.Phase.RETURNING) {
                lowest = Math.min(lowest, above);
            }
            steepest = Math.max(steepest, Math.toDegrees(Math.acos(Vec3.clamp(body.state().up().y(), -1, 1))));
        }

        double above() {
            return body.state().position().y() - land.height(body.state().position().x(), body.state().position().z());
        }

        boolean until(Hands hands, double most, Predicate<Flight> done) {
            for (int i = 0; i < most * 20; i++) {
                tick(hands);
                if (done.test(this)) {
                    return true;
                }
            }
            return false;
        }

        void fly(Hands hands, double seconds) {
            until(hands, seconds, f -> false);
        }

        /** Up to a height, and level there. */
        Flight up(double height) {
            fly(FAST, 9);
            assertTrue(until(new Hands(0, 1, true), 90, f -> f.above() > height), "it should climb, but is at " + above());
            fly(FAST, 5);
            return this;
        }
    }

    private static final SurveyPilot.Land FLAT = (x, z) -> 0;
    private static final SurveyPilot.Land HILLS = (x, z) -> Math.floor(Vec3.clamp((Math.hypot(x, z) - 200) / 500, 0, 1) * (30 + 28 * Math.sin(x / 75) * Math.cos(z / 90)));

    @Test
    void takesOffByItselfOnceItIsFastEnough() {
        Flight f = new Flight(FLAT);
        assertTrue(f.until(FAST, 25, x -> x.above() > 2), "it should leave the ground, but does " + f.body.state().velocity().length());
        double strip = f.body.state().position().z();
        assertTrue(strip > 35 && strip < 90, "a runway players can build, not " + strip);
        assertTrue(Math.abs(f.body.state().position().x()) < 1.5, "straight ahead");
        f.fly(FAST, 12);
        assertEquals(26, f.body.state().velocity().length(), 3);
        assertTrue(f.above() > 8, "level a little above the ground, not at " + f.above());
    }

    @Test
    void staysPutWithTheBrakesOnAndTurnsOnTheGround() {
        Flight f = new Flight(FLAT);
        f.fly(SLOW, 8);
        assertTrue(f.body.state().position().horizontalLength() < 0.5);
        f.until(new Hands(1, 0, true), 12, x -> x.body.state().velocity().length() > 4);
        f.fly(SLOW, 4);
        assertTrue(Math.abs(f.body.state().yawDegrees()) > 8, "it should have turned, not " + f.body.state().yawDegrees());
        assertTrue(f.body.state().velocity().length() < 0.1, "and stopped");
    }

    @Test
    void turnsAndKeepsItsHeight() {
        Flight f = new Flight(FLAT).up(80);
        double before = f.body.state().position().y();
        double yaw = f.body.state().yawDegrees();
        double turned = 0;
        double low = 1000;
        double high = 0;
        for (int i = 0; i < 400 && turned < 180; i++) {
            f.tick(new Hands(1, 0, true));
            double now = f.body.state().yawDegrees();
            turned += Math.abs(Math.IEEEremainder(now - yaw, 360));
            yaw = now;
            low = Math.min(low, f.body.state().position().y());
            high = Math.max(high, f.body.state().position().y());
            if (turned >= 180) {
                assertTrue(i > 80 && i < 280, "a gentle half turn, not one in " + i / 20.0 + " s");
            }
        }
        assertTrue(turned >= 180, "it only turned " + turned);
        assertTrue(low > before - 9 && high < before + 12, "level, but it was between " + (low - before) + " and " + (high - before));
    }

    /** Only the keys: slow, down, and hands off near the ground or not. */
    @Test
    void comesDownGentlyHoweverLateTheKeyIsLetGo() {
        for (boolean fast : new boolean[]{false, true}) {
            Flight f = new Flight(FLAT).up(50);
            assertTrue(f.until(new Hands(0, -1, fast), 60, x -> x.body.wheelsDown() > 0), "it should come down, but is at " + f.above());
            assertTrue(f.hardest < 2.6, "softly, not at " + f.hardest);
            double from = f.body.state().position().z();
            assertTrue(f.until(SLOW, 30, x -> x.body.state().velocity().length() < 0.2), "and stop");
            assertTrue(f.body.state().position().z() - from < 90, "within a runway, not " + (f.body.state().position().z() - from));
            assertTrue(f.steepest < 65 && f.body.state().up().y() > 0.99, "upright");
        }
    }

    @Test
    void cannotBeStalledWithTheKeys() {
        Flight f = new Flight(FLAT).up(60);
        double low = 1000;
        for (int i = 0; i < 1200; i++) {
            f.tick(new Hands(i % 300 < 150 ? 1 : -1, 1, false));
            low = Math.min(low, f.above());
        }
        assertTrue(low > 40, "slow and pulling up, it sank to " + low);
    }

    @Test
    void circlesWithNobodyThereAndGoesHomeWhenTheFuelRunsLow() {
        for (SurveyPilot.Land land : List.of(FLAT, HILLS)) {
            Flight f = new Flight(land).up(70);
            f.fly(FAST, 40);
            Vec3 left = f.body.state().position();
            f.fly(null, 60);
            assertEquals(StrikePilot.Phase.HOLDING, f.pilot.phase());
            assertTrue(f.body.state().position().horizontalDistance(left) < 260, "it should wait there, not " + f.body.state().position().horizontalDistance(left) + " away");
            f.fuel.set(f.pilot.homeward(f.body.state()) + Vehicles.TB2.fuel().litres() * StrikePilot.RESERVE);
            assertTrue(f.until(null, 5, x -> x.pilot.phase() == StrikePilot.Phase.RETURNING));
            f.fly(null, 100);
            double away = f.body.state().position().horizontalDistance(f.pilot.home());
            assertTrue(away > 40 && away < 150, "round its runway, not " + away + " from it");
            assertFalse(f.fuel.isEmpty(), "with some left to land on");
            assertTrue(f.lowest > 25, "clear of the hills, not " + f.lowest);
            f.tick(FAST);
            assertEquals(StrikePilot.Phase.FLOWN, f.pilot.phase());
        }
    }

    @Test
    void aFullTankLastsForLong() {
        Flight f = new Flight(FLAT).up(80);
        double before = f.fuel.litres();
        f.fly(FAST, 60);
        double minutes = Vehicles.TB2.fuel().litres() / (before - f.fuel.litres());
        assertTrue(minutes > 20 && minutes < 60, "not " + minutes + " minutes");
        assertEquals(f.pilot.perSecond(), (before - f.fuel.litres()) / 60, f.pilot.perSecond() * 0.4, "and it should know what it burns");
    }

    @Test
    void stopsByItselfIfNobodyIsThereOnTheRunway() {
        Flight f = new Flight(FLAT);
        f.until(FAST, 20, x -> x.body.state().velocity().length() > 10);
        assertTrue(f.until(null, 20, x -> !x.pilot.isAway()), "it should stop");
        assertTrue(f.above() < 0.2);
    }
}
