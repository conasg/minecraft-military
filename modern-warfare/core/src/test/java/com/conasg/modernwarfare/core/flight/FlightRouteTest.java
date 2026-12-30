package com.conasg.modernwarfare.core.flight;

import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.map.SmoothLine;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sim.LaunchScenario;
import com.conasg.modernwarfare.core.survey.Route;
import com.conasg.modernwarfare.core.terrain.FlatTerrain;
import com.conasg.modernwarfare.core.terrain.SineHillsTerrain;
import com.conasg.modernwarfare.core.terrain.TerrainSampler;
import com.conasg.modernwarfare.core.warhead.WarheadRegistry;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** That missiles and drones fly the line drawn on the map and still hit. */
class FlightRouteTest {

    private static final double GROUND = 64;
    private static final double DT = 1.0 / 80;
    private static final Vec3 START = new Vec3(0, GROUND + 1, 0);
    private static final MissileConfig DRONE = OwaProfileTest.owaConfig();
    /** The same as the round in the game. */
    private static final MissileConfig MISSILE = MissileConfig.builder().gravity(20).maxThrustAccel(44.8).dragCoeff(0.007).aeroTurnCoeff(0.12)
            .maxLateralG(15).ejectSpeed(20).ignitionDelay(3).clearanceHeight(100).tipOverTime(1.6).acquisitionExitSpeed(36).cruiseClearance(9)
            .lookAhead(42).terminalRange(110).popUpHeight(24).commitRange(28).hitRadius(2.2).maxFlightTime(90).build();

    /** How a flight went. */
    private record Flown(FlightController flight, double strayed, List<Vec3> track) {
        double nearest(Vec3 place) {
            return track.stream().mapToDouble(at -> at.horizontalDistance(place)).min().orElseThrow();
        }
    }

    private static Flown fly(FlightController flight, Vec3 target, List<Vec3> corners, MissileConfig config) {
        List<Vec3> all = new ArrayList<>(List.of(START));
        all.addAll(corners);
        all.add(target);
        SmoothLine line = FlightRoute.line(all, config);
        List<Vec3> track = new ArrayList<>();
        double strayed = 0;
        for (int i = 0; !flight.status().isTerminal(); i++) {
            flight.step(DT);
            if (i % 20 == 0) {
                Vec3 at = flight.state().position();
                track.add(at);
                if (at.horizontalDistance(START) > 120) {
                    double off = Double.POSITIVE_INFINITY;
                    for (int k = 1; k < line.points().size(); k++) {
                        off = Math.min(off, Route.fromSegment(at, line.points().get(k - 1), line.points().get(k)));
                    }
                    strayed = Math.max(strayed, off);
                }
            }
        }
        return new Flown(flight, strayed, track);
    }

    private static FlightController launch(Vec3 target, TerrainSampler land, MissileConfig config) {
        if (config == DRONE) {
            return LaunchScenario.railLaunch(new RailLaunch(START.add(0, 2, 0), new Vec3(1, 1, 0).normalize()), target, land, config, WarheadRegistry.defaultWarhead());
        }
        return LaunchScenario.coldLaunch(START, target, land, config);
    }

    @Test
    void theyGoRoundWhatIsInTheWay() {
        Vec3 target = new Vec3(1600, GROUND, 0);
        Vec3 danger = new Vec3(800, GROUND, 0);
        List<Vec3> corners = List.of(new Vec3(250, 0, 450), new Vec3(800, 0, 620), new Vec3(1350, 0, 450));
        for (MissileConfig config : List.of(MISSILE, DRONE)) {
            FlightController direct = launch(target, new FlatTerrain(GROUND), config);
            assertTrue(fly(direct, target, List.of(), config).nearest(danger) < 20, "straight there leads right over it");
            FlightController flight = launch(target, new FlatTerrain(GROUND), config);
            flight.follow(corners);
            Flown flown = fly(flight, target, corners, config);
            assertEquals(FlightStatus.HIT, flight.status());
            assertTrue(flown.nearest(danger) > 480, "it came within " + flown.nearest(danger));
            assertTrue(flown.strayed < 12, "it should fly the line on the map, but strayed " + flown.strayed);
        }
    }

    @Test
    void sharpCornersHillsAndTheTargetOnTheWayAreNoTrouble() {
        Vec3 target = new Vec3(700, GROUND, 0);
        // Past the target, back behind the start and in from the far side
        List<Vec3> corners = List.of(new Vec3(400, 0, 0), new Vec3(1100, 0, 30), new Vec3(-300, 0, 300), new Vec3(650, 0, 500));
        for (MissileConfig config : List.of(MISSILE, DRONE)) {
            for (TerrainSampler land : List.of(new FlatTerrain(GROUND), new SineHillsTerrain(GROUND, 10, 220))) {
                Vec3 there = target.withY(land.groundHeight(target.x(), target.z()));
                FlightController flight = launch(there, land, config);
                flight.follow(corners);
                Flown flown = fly(flight, there, corners, config);
                assertEquals(FlightStatus.HIT, flight.status(), "at " + flight.impactPoint());
                assertTrue(flown.nearest(corners.get(2)) < 120, "it left out a corner by " + flown.nearest(corners.get(2)));
                assertTrue(flown.strayed < 25, "strayed " + flown.strayed);
            }
        }
    }

    /** It must look like something with wings: every turn builds up and eases off, however wildly the line was drawn. */
    @Test
    void theyNeverTurnInJerks() {
        Random random = new Random(5);
        for (int run = 0; run < 40; run++) {
            MissileConfig config = run % 2 == 0 ? DRONE : MISSILE;
            Vec3 target = new Vec3(500 + random.nextInt(400), GROUND, random.nextInt(800) - 400);
            List<Vec3> corners = new ArrayList<>();
            double way = random.nextDouble() * 6;
            Vec3 at = Vec3.ZERO;
            for (int i = 0; i < 2 + run % 11; i++) {
                way += random.nextDouble() * 2 - 1;
                double far = run % 3 == 0 ? 30 : 250;
                at = at.add(new Vec3(Math.sin(way) * far, 0, Math.cos(way) * far));
                corners.add(at);
            }
            FlightController flight = launch(target, new FlatTerrain(GROUND), config);
            flight.follow(corners);
            double heading = 0;
            double turned = 0;
            for (int tick = 0; !flight.status().isTerminal(); tick++) {
                for (int i = 0; i < 4; i++) {
                    flight.step(DT);
                }
                Vec3 v = flight.state().velocity();
                double now = Math.toDegrees(Math.atan2(v.x(), v.z()));
                double turn = Math.IEEEremainder(now - heading, 360);
                if (tick > 90 && flight.route() != null) {
                    assertTrue(Math.abs(turn - turned) < 2, "route " + run + ", tick " + tick + ": from " + turned + " to " + turn + " degrees a tick");
                }
                heading = now;
                turned = turn;
            }
        }
    }

    @Test
    void aCornerRightBesideTheTargetStillHits() {
        Vec3 target = new Vec3(600, GROUND, 0);
        for (MissileConfig config : List.of(MISSILE, DRONE)) {
            for (Vec3 last : List.of(new Vec3(600, 0, 40), new Vec3(640, 0, 0), new Vec3(602, 0, 1))) {
                FlightController flight = launch(target, new FlatTerrain(GROUND), config);
                flight.follow(List.of(last));
                fly(flight, target, List.of(last), config);
                assertEquals(FlightStatus.HIT, flight.status(), "with a corner at " + last);
            }
        }
    }

    @Test
    void itGoesOnWithItsRouteAfterTheWorldWasClosed() {
        Vec3 target = new Vec3(1200, GROUND, 0);
        List<Vec3> corners = List.of(new Vec3(400, 0, 400), new Vec3(900, 0, 400));
        FlightController before = LaunchScenario.coldLaunch(START, target, new FlatTerrain(GROUND), MISSILE);
        before.follow(corners);
        while (before.state().position().x() < 500) {
            before.step(DT);
        }
        assertTrue(before.route().along() > 500);
        FlightController after = LaunchScenario.coldLaunch(before.state().position(), target, new FlatTerrain(GROUND), MISSILE);
        after.restore(before.state(), before.phaseIndex(), before.phaseTime(), before.totalTime(), before.maxAltitude());
        after.resume(before.route().corners(), before.route().along());
        Flown flown = fly(after, target, corners, MISSILE);
        assertEquals(FlightStatus.HIT, after.status());
        assertTrue(flown.strayed < 12, "strayed " + flown.strayed);
        assertNull(after.route(), "at the end it goes for the target");
    }

    @Test
    void fuelRunsOutOnALongWayRound() {
        assertTrue(FlightRoute.reaches(6000, MISSILE));
        assertFalse(FlightRoute.reaches(7000, MISSILE));
        // What the map says must hold: a route that is just short enough gets there
        Vec3 target = new Vec3(3000, GROUND, 0);
        List<Vec3> corners = List.of(new Vec3(1500, 0, 2700));
        double length = FlightRoute.line(List.of(START, corners.getFirst(), target), MISSILE).length();
        assertTrue(FlightRoute.reaches(length, MISSILE), "length " + length);
        FlightController flight = LaunchScenario.coldLaunch(START, target, new FlatTerrain(GROUND), MISSILE);
        flight.follow(corners);
        fly(flight, target, corners, MISSILE);
        assertEquals(FlightStatus.HIT, flight.status());
        assertEquals(FlightRoute.seconds(length, MISSILE), flight.totalTime(), 5);
    }

    /** Let go high up by a plane, whichever way that is heading. */
    @Test
    void planesSendThemRoundToo() {
        Vec3 target = new Vec3(1600, GROUND, 0);
        Vec3 danger = new Vec3(800, GROUND, 0);
        List<Vec3> corners = List.of(new Vec3(250, 0, 450), new Vec3(800, 0, 620), new Vec3(1350, 0, 450));
        for (double height : new double[] {120, 400}) {
            for (Vec3 speed : List.of(new Vec3(55, -4, 0), new Vec3(-55, -4, 0), new Vec3(0, -4, -55), new Vec3(0, -4, 90))) {
                FlightController flight = LaunchScenario.dropped(new MissileState(START.add(0, height, 0), speed), target, new FlatTerrain(GROUND), MISSILE,
                        WarheadRegistry.defaultWarhead());
                flight.follow(corners);
                Flown flown = fly(flight, target, corners, MISSILE);
                assertEquals(FlightStatus.HIT, flight.status(), "from " + height + " at " + speed);
                assertTrue(flown.nearest(danger) > 480, "from " + height + " at " + speed + " it came within " + flown.nearest(danger));
            }
        }
    }
}
