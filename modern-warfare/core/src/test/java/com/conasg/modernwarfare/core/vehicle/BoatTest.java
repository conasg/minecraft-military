package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** How the boat floats, skims, turns, runs aground and goes down. The water's surface is at 0. */
class BoatTest {

    private static final DriverInput AHEAD = new DriverInput(1, 0, false);
    private static final DriverInput ASTERN = new DriverInput(-1, 0, false);
    private static final DriverInput LEFT = new DriverInput(1, 1, false);
    private static final Ground SEA = Ground.of(List.of()).with((x, z) -> 0);
    /** As the edge of a beach in the game: a block's top is a little above the water beside it. */
    private static final double BEACH = 0.11;

    private static VehicleBody afloat() {
        VehicleBody boat = new VehicleBody(Vehicles.RIB, VehicleState.parked(new Vec3(0, -0.3, 0), VehicleState.facing(0)));
        run(boat, DriverInput.PARKED, SEA, 4);
        return boat;
    }

    private static void run(VehicleBody boat, DriverInput input, Ground ground, double seconds) {
        for (int i = 0; i < seconds * 20; i++) {
            boat.tick(input, ground);
        }
    }

    private static double nose(VehicleBody boat) {
        return Math.toDegrees(Math.asin(boat.state().forward().y()));
    }

    /** Degrees to the left. */
    private static double lean(VehicleBody boat) {
        return Math.toDegrees(Math.asin(boat.state().up().dot(Vec3.UP.cross(boat.state().forward().horizontalUnit()))));
    }

    @Test
    void floatsLevelAndCanRest() {
        VehicleBody boat = afloat();
        assertEquals(-0.4, boat.state().position().y(), 0.03);
        assertEquals(0, nose(boat), 1);
        assertEquals(0, lean(boat), 0.5);
        assertTrue(boat.state().velocity().length() < 0.02 && boat.state().spin().length() < 0.02, "never comes to rest");
    }

    @Test
    void climbsOntoTheTopOfTheWaterAndSkims() {
        VehicleBody boat = afloat();
        double steepest = 0;
        for (int i = 0; i < 60; i++) {
            boat.tick(AHEAD, SEA);
            steepest = Math.max(steepest, nose(boat));
        }
        assertTrue(steepest > 4 && steepest < 12, "climbs over its bow wave at " + steepest);
        run(boat, AHEAD, SEA, 12);
        assertEquals(Vehicles.RIB.engine().topSpeed(), boat.state().forwardSpeed(), 1.5);
        assertTrue(boat.state().position().y() > -0.16, "still ploughs, at " + boat.state().position().y());
        assertEquals(2, nose(boat), 1.5);
        run(boat, DriverInput.NONE, SEA, 8);
        assertTrue(boat.state().forwardSpeed() < 2, "coasts at " + boat.state().forwardSpeed());
        assertTrue(boat.state().position().y() < -0.35, "should have sunk back");
    }

    @Test
    void leansIntoItsTurnsAndSlidesALittle() {
        VehicleBody boat = afloat();
        run(boat, AHEAD, SEA, 10);
        double was = boat.state().yawDegrees();
        run(boat, LEFT, SEA, 4);
        assertTrue(lean(boat) > 10 && lean(boat) < 26, "leans " + lean(boat));
        assertTrue(boat.state().spin().y() > 0.2, "turns " + boat.state().spin());
        assertTrue(boat.state().yawDegrees() < was - 50, "came round to " + boat.state().yawDegrees());
        double slides = -boat.state().velocity().dot(Vec3.UP.cross(boat.state().forward().horizontalUnit()));
        assertTrue(slides > 0.5 && slides < 5, "slides " + slides);
        assertTrue(boat.state().forwardSpeed() > 14);
    }

    @Test
    void turnsOnTheSpotWithItsPropellersOnly() {
        VehicleBody boat = afloat();
        run(boat, LEFT, SEA, 1);
        assertTrue(boat.state().spin().y() > 0.15, "turns " + boat.state().spin());
        VehicleBody still = afloat();
        run(still, new DriverInput(0, 1, false), SEA, 2);
        assertEquals(0, still.state().spin().y(), 0.01);
    }

    @Test
    void ridesWavesWithoutHoppingOnAfterwards() {
        VehicleBody boat = afloat();
        run(boat, AHEAD, SEA, 12);
        double hardest = 0;
        for (int i = 0; i < 400; i++) {
            Vec3 was = boat.state().velocity();
            boat.tick(AHEAD, SEA.with(SEA.surface().rough(i * 0.05, 0.12)));
            hardest = Math.max(hardest, boat.state().velocity().sub(was).length());
            assertTrue(boat.state().up().y() > 0.97, "thrown about");
        }
        assertTrue(hardest > 0.1 && hardest < 1.5, "knocks " + hardest);
        run(boat, AHEAD, SEA, 4);
        assertEquals(0, boat.state().velocity().y(), 0.05);
    }

    @Test
    void listsWithAHoledTubeAndStillGetsHome() {
        VehicleBody boat = afloat();
        boat.hole(true, false, false);
        run(boat, DriverInput.PARKED, SEA, 5);
        assertTrue(lean(boat) > 2 && lean(boat) < 25, "lists " + lean(boat));
        boat.hole(true, true, false);
        run(boat, AHEAD, SEA, 12);
        assertTrue(boat.state().forwardSpeed() > 10 && boat.state().up().y() > 0.9, boat.state().toString());
    }

    @Test
    void aWreckGoesDownSlowly() {
        VehicleBody boat = afloat();
        boat.hole(true, true, true);
        run(boat, DriverInput.PARKED, SEA, 2);
        assertTrue(boat.state().position().y() > -5, "drops like a stone, to " + boat.state().position().y());
        run(boat, DriverInput.PARKED, SEA, 10);
        assertTrue(boat.state().position().y() < -3, "still floats at " + boat.state().position().y());
    }

    @Test
    void runsAgroundAndGetsOffAgain() {
        List<Box> sand = new ArrayList<>();
        for (int x = -4; x < 4; x++) {
            for (int z = 14; z < 30; z++) {
                sand.add(new Box(x, BEACH - 1, z, x + 1, BEACH, z + 1));
            }
        }
        Ground shore = Ground.of(sand).with((x, z) -> z < 14 ? 0 : Double.NEGATIVE_INFINITY);
        VehicleBody boat = afloat();
        while (boat.state().position().z() < 9.5) {
            boat.tick(boat.state().forwardSpeed() > 4 ? DriverInput.NONE : AHEAD, shore);
        }
        run(boat, DriverInput.NONE, shore, 4);
        double stuck = boat.state().position().z();
        assertTrue(stuck > 10 && stuck < 18, "stopped at " + stuck);
        assertTrue(boat.state().up().y() > 0.9, "lies at " + boat.state().up());
        run(boat, ASTERN, shore, 10);
        assertTrue(boat.state().position().z() < stuck - 5, "stuck at " + boat.state().position().z());
    }

    @Test
    void hasNoPushOnLand() {
        List<Box> floor = new ArrayList<>();
        for (int x = -4; x < 4; x++) {
            for (int z = -6; z < 10; z++) {
                floor.add(new Box(x, -1, z, x + 1, 0, z + 1));
            }
        }
        VehicleBody boat = new VehicleBody(Vehicles.RIB, VehicleState.parked(new Vec3(0, 0.1, 0), VehicleState.facing(0)));
        run(boat, AHEAD, Ground.of(floor), 4);
        assertEquals(0, boat.state().position().z(), 0.5);
        assertFalse(boat.isOnItsSide());
    }

    @Test
    void isBuiltOnWaterOnly() {
        Blueprint plan = Blueprint.ALL.stream().filter(b -> b.vehicle() == Vehicles.RIB).findFirst().orElseThrow();
        assertTrue(plan.suits(true));
        assertFalse(plan.suits(false));
        BuildZone zone = BuildZone.between(0, 0, 0, 4, 0, 8);
        assertTrue(zone.fits(Vehicles.RIB, 0));
        assertEquals(24, zone.wetted(Vehicles.RIB, 0).size(), 6);
    }

    @Test
    void shotsLetTheAirOut() {
        VehicleDamage damage = new VehicleDamage(Vehicles.RIB);
        for (int i = 0; i < 3 && !damage.isTubeLost(true); i++) {
            damage.shell(new Vec3(10, 0.75, 0), new Vec3(-1, 0, 0), ShellKind.BULLET);
        }
        assertTrue(damage.isTubeLost(true));
        assertFalse(damage.isTubeLost(false));
        assertFalse(damage.isWreck());
    }

    @Test
    void theHelmGoesToTheChartFirst() {
        assertEquals(1, Vehicles.RIB.seatAfter(0, seat -> true));
        assertEquals(0, Vehicles.RIB.seatAfter(7, seat -> true), "and round again");
    }
}
