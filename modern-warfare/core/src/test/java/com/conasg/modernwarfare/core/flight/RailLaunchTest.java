package com.conasg.modernwarfare.core.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sim.LaunchScenario;
import com.conasg.modernwarfare.core.terrain.FlatTerrain;
import com.conasg.modernwarfare.core.warhead.MarkerWarhead;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The attack drone leaves its rail in a straight line, turns gently and gets where it is sent. */
class RailLaunchTest {

    private static final double DT = 1.0 / 80.0;
    private static final Vec3 UP_THE_RAIL = new Vec3(1, 1, 0).normalize();

    private static FlightController launch(double targetBearingDegrees) {
        double bearing = Math.toRadians(targetBearingDegrees);
        Vec3 target = new Vec3(400 * Math.cos(bearing), 0, 400 * Math.sin(bearing));
        return LaunchScenario.railLaunch(new RailLaunch(new Vec3(0, 1, 0), UP_THE_RAIL), target,
                new FlatTerrain(0), OwaProfileTest.owaConfig(), new MarkerWarhead());
    }

    @Test
    void sitsStillThenGoesStraightUpTheRail() {
        FlightController flight = launch(90);
        while (flight.rail() != null) {
            flight.step(DT);
            Vec3 moved = flight.state().position().sub(new Vec3(0, 1, 0));
            assertTrue(flight.motorBurning() || moved.length() == 0, "moved before the booster lit");
            assertEquals(moved.length(), moved.dot(UP_THE_RAIL), 1.0e-6, "left the line of the rail");
            assertTrue(flight.attitude().dot(UP_THE_RAIL) > 0.99999, "turned on the rail");
        }
        assertTrue(flight.state().speed() > 25, "too slow to fly at " + flight.state().speed());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 45, 90, 135, 180, -90})
    void turnsGentlyAndHitsWhereverTheTargetIs(int bearing) {
        FlightController flight = launch(bearing);
        Vec3 before = flight.attitude();
        double highest = 0;
        while (!flight.status().isTerminal()) {
            for (int i = 0; i < 4; i++) {
                flight.step(DT);
            }
            double height = flight.state().position().y();
            if (flight.totalTime() < 8) {
                Vec3 nose = flight.attitude();
                double turned = Math.toDegrees(Math.acos(Math.min(1.0, before.dot(nose))));
                assertTrue(turned < 5.0, "snapped round by " + turned + " degrees at " + flight.totalTime());
                assertTrue(nose.y() < 0.75, "pitched up to loop");
                before = nose;
                highest = Math.max(highest, height);
                assertTrue(height >= 1.0 && (height > 6 || height >= highest - 0.01), "sank after launch");
            }
        }
        assertEquals(FlightStatus.HIT, flight.status());
    }

    @Test
    void resumesOnTheRailAfterASave() {
        FlightController flight = launch(0);
        while (flight.totalTime() < RailLaunch.RUN_UP + 0.4) {
            flight.step(DT);
        }
        FlightController loaded = launch(0);
        loaded.restore(flight.state(), flight.phaseIndex(), flight.phaseTime(), flight.totalTime(), 0);
        loaded.startOnRail(RailLaunch.resumed(flight.state().position(), UP_THE_RAIL, flight.totalTime()));
        for (int i = 0; i < 200; i++) {
            flight.step(DT);
            loaded.step(DT);
        }
        assertTrue(flight.state().position().distance(loaded.state().position()) < 1.0e-6, "took another path");
    }
}
