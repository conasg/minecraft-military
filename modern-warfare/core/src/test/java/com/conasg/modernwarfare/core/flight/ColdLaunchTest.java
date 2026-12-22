package com.conasg.modernwarfare.core.flight;

import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.TargetSource;
import com.conasg.modernwarfare.core.intercept.ColdLaunch;
import com.conasg.modernwarfare.core.intercept.InterceptorFuze;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sim.LaunchScenario;
import com.conasg.modernwarfare.core.terrain.FlatTerrain;
import com.conasg.modernwarfare.core.warhead.MarkerWarhead;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Interceptors pop out of the tube, hang, light, and meet the threat a safe distance away. */
class ColdLaunchTest {

    private static final double DT = 1.0 / 80.0;
    private static final Vec3 TUBE = new Vec3(0, 2, 0);

    private final MissileConfig config = MissileConfig.builder()
            .gravity(20).maxThrustAccel(110).dragCoeff(0.010).aeroTurnCoeff(0.35).maxLateralG(16)
            .ejectSpeed(20).ignitionDelay(3).clearanceHeight(100).tipOverTime(1.6)
            .hitRadius(3.5).maxFlightTime(75).build();

    private static final class Threat implements TargetSource {
        private Vec3 pos;
        private final Vec3 vel;
        private boolean alive = true;

        Threat(Vec3 pos, Vec3 vel) {
            this.pos = pos;
            this.vel = vel;
        }

        @Override
        public Vec3 position() {
            return pos;
        }

        @Override
        public Vec3 velocity() {
            return vel;
        }

        @Override
        public boolean isValid() {
            return alive;
        }
    }

    private FlightController launch(Threat threat, double arming) {
        return LaunchScenario.coldInterceptor(TUBE, threat, new FlatTerrain(0), config, new MarkerWarhead(),
                new InterceptorFuze(arming));
    }

    private static void step(FlightController flight, Threat threat) {
        flight.step(DT);
        threat.pos = threat.pos.add(threat.vel.scale(DT));
    }

    @Test
    void popsUpSlowsThenLights() {
        Threat threat = new Threat(new Vec3(400, 60, 0), new Vec3(-60, 0, 0));
        FlightController flight = launch(threat, 40);
        while (!flight.motorBurning()) {
            step(flight, threat);
        }
        double height = flight.state().position().y() - TUBE.y();
        assertTrue(height > 6 && height < 12, "lit at height " + height);
        assertTrue(flight.state().velocity().y() > 0, "should light before it starts to fall");
        assertTrue(flight.state().speed() < 10, "should have slowed, at " + flight.state().speed());
        assertEquals(ColdLaunch.coastTime(config), flight.totalTime(), 0.2);
    }

    @Test
    void theSolutionPredictsTheRealIntercept() {
        for (Vec3 from : new Vec3[]{new Vec3(300, 40, 0), new Vec3(0, 25, -500), new Vec3(150, 120, 150)}) {
            Vec3 vel = new Vec3(0, 20, 0).sub(from).horizontalUnit().scale(60);
            Threat threat = new Threat(from, vel);
            var solution = ColdLaunch.solve(TUBE, config, 60, from, vel, Vec3.ZERO).orElseThrow();
            FlightController flight = launch(threat, 40);
            while (!flight.status().isTerminal()) {
                step(flight, threat);
            }
            assertEquals(FlightStatus.HIT, flight.status(), "from " + from);
            assertEquals(solution.time(), flight.totalTime(), 0.6, "from " + from);
            assertTrue(flight.impactPoint().distance(solution.point()) < 25, "from " + from);
        }
    }

    /** A low, close threat needs the rocket to pop up and then come straight back down onto it. */
    @Test
    void everyShotItAcceptsAgainstALowThreatConnects() {
        for (double range = 120; range <= 300; range += 20) {
            for (double speed : new double[]{40, 60, 80}) {
                for (double side : new double[]{0, 20, 40}) {
                    Vec3 from = new Vec3(range, 10, side);
                    Vec3 vel = new Vec3(-speed, 0, 0);
                    var solution = ColdLaunch.solve(TUBE, config, 60, from, vel, Vec3.ZERO);
                    if (solution.isEmpty() || solution.get().point().x() < 0) {
                        continue;
                    }
                    Threat threat = new Threat(from, vel);
                    FlightController flight = launch(threat, 36);
                    while (!flight.status().isTerminal()) {
                        step(flight, threat);
                    }
                    String shot = "range " + range + " speed " + speed + " side " + side;
                    assertEquals(FlightStatus.HIT, flight.status(), shot);
                    assertTrue(flight.impactPoint().distance(TUBE) > 50, shot + " burst too close");
                }
            }
        }
    }

    @Test
    void refusesToMeetTheThreatOnItsOwnDoorstep() {
        Vec3 near = new Vec3(90, 20, 0);
        Vec3 vel = new Vec3(-60, 0, 0);
        assertTrue(ColdLaunch.solve(TUBE, config, 60, near, vel, Vec3.ZERO).isEmpty());
        assertTrue(ColdLaunch.solve(TUBE, config, 0, near, vel, Vec3.ZERO).isPresent());
    }

    @Test
    void doesNotBurstBesideTheBattery() {
        Threat hovering = new Threat(new Vec3(0, 14, 0), Vec3.ZERO);
        FlightController flight = launch(hovering, 40);
        while (!flight.status().isTerminal()) {
            step(flight, hovering);
        }
        assertFalse(flight.status() == FlightStatus.HIT
                && flight.impactPoint().distance(TUBE) < 35, "burst " + flight.impactPoint());
    }

    @Test
    void climbsAwayAndSelfDestructsWhenTheThreatIsGone() {
        Threat threat = new Threat(new Vec3(250, 12, 0), new Vec3(-10, 0, 0));
        FlightController flight = launch(threat, 40);
        for (int i = 0; i < 80 * 2; i++) {
            step(flight, threat);
        }
        assertFalse(flight.status().isTerminal());
        threat.alive = false;
        while (!flight.status().isTerminal()) {
            step(flight, threat);
        }
        assertEquals(FlightStatus.EXPIRED, flight.status());
        assertTrue(flight.impactPoint().y() >= 25, "self-destructed at height " + flight.impactPoint().y());
    }

    @Test
    void clearsAHillInTheWay() {
        Threat threat = new Threat(new Vec3(260, 14, 0), Vec3.ZERO);
        FlightController flight = LaunchScenario.coldInterceptor(TUBE, threat,
                (x, z) -> x > 60 && x < 180 ? 28 : 0, config, new MarkerWarhead(), new InterceptorFuze(40));
        while (!flight.status().isTerminal()) {
            step(flight, threat);
        }
        assertEquals(FlightStatus.HIT, flight.status());
    }
}
