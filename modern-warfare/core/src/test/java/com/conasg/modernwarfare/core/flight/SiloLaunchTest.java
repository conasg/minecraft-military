package com.conasg.modernwarfare.core.flight;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.TargetSource;
import com.conasg.modernwarfare.core.ballistic.BallisticConfig;
import com.conasg.modernwarfare.core.ballistic.BallisticMissile;
import com.conasg.modernwarfare.core.ballistic.BallisticSolver;
import com.conasg.modernwarfare.core.intercept.InterceptorFuze;
import com.conasg.modernwarfare.core.intercept.InterceptorProfiles;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sim.LaunchScenario;
import com.conasg.modernwarfare.core.terrain.TerrainSampler;
import com.conasg.modernwarfare.core.warhead.MarkerWarhead;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Rounds launched from the bottom of a shaft one block wide come out of the top. */
class SiloLaunchTest {

    private static final double DT = 1.0 / 80.0;
    private static final Vec3 TARGET = new Vec3(400.5, 0, 60.5);

    /** Flat ground at zero, with a one-block hole at the origin. */
    private static TerrainSampler shaft(int depth) {
        return (x, z) -> Math.floor(x) == 0 && Math.floor(z) == 0 ? -depth : 0;
    }

    private static Vec3 tube(int depth) {
        return new Vec3(0.5, -depth + 0.5, 0.5);
    }

    private static void flyOut(Flight flight, int depth) {
        while (flight.state().position().y() < 10 && !flight.status().isTerminal()) {
            flight.step(DT);
        }
        assertTrue(flight.status() == FlightStatus.FLYING,
                "hit the shaft wall " + flight.impactPoint() + " from a depth of " + depth);
    }

    private static MissileConfig coldCruise() {
        return MissileConfig.builder().gravity(20).maxThrustAccel(44.8).dragCoeff(0.007).aeroTurnCoeff(0.12)
                .maxLateralG(15).ejectSpeed(20).ignitionDelay(3).clearanceHeight(100).tipOverTime(1.6)
                .acquisitionExitSpeed(36).cruiseClearance(9).lookAhead(42)
                .maxClimbAngleRad(Math.toRadians(35)).maxDescentAngleRad(Math.toRadians(25)).terminalRange(110)
                .popUpHeight(24).commitRange(28).hitRadius(2.2).maxFlightTime(90).build();
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 5, 9, 12, 20, 40})
    void cruiseMissileClimbsOutAndStillHits(int depth) {
        FlightController flight = LaunchScenario.coldLaunch(tube(depth), TARGET, shaft(depth), coldCruise());
        flyOut(flight, depth);
        while (!flight.status().isTerminal()) {
            flight.step(DT);
        }
        assertTrue(flight.status() == FlightStatus.HIT, "ended " + flight.status() + " at " + flight.impactPoint());
    }

    /** Its tail is two blocks behind its middle and an open hatch stands a block above the tube. */
    @Test
    void risesStraightUntilItsTailIsClear() {
        FlightController flight = LaunchScenario.coldLaunch(tube(0), TARGET, shaft(0), coldCruise());
        while (flight.state().position().y() < tube(0).y() + 3.9) {
            flight.step(DT);
            assertTrue(!flight.clearOfTube(), "wings may not open yet");
            assertTrue(Math.abs(flight.state().position().x() - 0.5) < 0.01, "drifted sideways in the tube");
            assertTrue(flight.attitude().y() > 0.999, "leaned over in the tube");
        }
    }

    @Test
    void noseSwingsOverSmoothly() {
        FlightController flight = LaunchScenario.coldLaunch(tube(0), TARGET, shaft(0), coldCruise());
        Vec3 before = flight.attitude();
        double turnedBefore = 0;
        for (int tick = 0; tick < 60; tick++) {
            for (int i = 0; i < 4; i++) {
                flight.step(DT);
            }
            Vec3 nose = flight.attitude();
            double turned = Math.toDegrees(Math.acos(Math.min(1.0, before.dot(nose))));
            assertTrue(turned < 9.0, "snapped round by " + turned + " degrees in tick " + tick);
            assertTrue(Math.abs(turned - turnedBefore) < 5.0, "jerked in tick " + tick);
            before = nose;
            turnedBefore = turned;
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 5, 12, 20, 40})
    void quickLightingDroneClimbsOut(int depth) {
        MissileConfig config = MissileConfig.builder().ejectSpeed(26).clearanceHeight(8).tipOverTime(1).build();
        flyOut(LaunchScenario.coldLaunch(tube(depth), TARGET, shaft(depth), config), depth);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 5, 12, 20, 40})
    void interceptorClimbsOut(int depth) {
        flyOut(LaunchScenario.coldInterceptor(tube(depth), TargetSource.fixed(new Vec3(300, 60, 0)), shaft(depth),
                InterceptorProfiles.ANTI_AIR, new MarkerWarhead(), new InterceptorFuze(36)), depth);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 5, 12, 20})
    void ballisticMissileClimbsOut(int depth) {
        BallisticConfig config = BallisticConfig.defaults();
        BallisticSolver.Solution aim = BallisticSolver.solve(tube(depth), TARGET, config).orElseThrow();
        flyOut(new BallisticMissile(config, new MarkerWarhead(), shaft(depth), TARGET, aim.loftRad(),
                aim.azimuthRad(), tube(depth)), depth);
    }
}
