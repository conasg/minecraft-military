package com.conasg.modernwarfare.core.flight;

import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sim.LaunchScenario;
import com.conasg.modernwarfare.core.terrain.FlatTerrain;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The one-way attack drone profile (Shahed-style): a LOW-thrust airframe through the standard
 * guidance stack. The interesting physics claim: it cruises slow (thrust/drag equilibrium ~20
 * blocks/s), but in the terminal dive gravity dominates the weak motor and it arrives much
 * faster — the speed-up is emergent, not scripted.
 */
class OwaProfileTest {

    private static final double GROUND = 64.0;
    private static final double DT = 1.0 / 80;

    /** The slow airframe — mirrored by the in-game round's config. */
    static MissileConfig owaConfig() {
        return MissileConfig.builder()
                .maxThrustAccel(4.4).dragCoeff(0.011)          // cruise equilibrium ~20 blocks/s, lower dive drag
                // Rocket-assisted takeoff (the real Shahed launch): a hot eject buys the altitude
                // and airspeed the weak cruise motor needs before it can hold itself up.
                .ejectSpeed(26).clearanceHeight(8).tipOverTime(1.0)
                .acquisitionExitSpeed(14)
                .cruiseClearance(22).lookAhead(40)             // higher, lazier route
                .maxClimbAngleRad(Math.toRadians(12))          // a weak motor can't climb steeply
                .maxDescentAngleRad(Math.toRadians(20))
                .terminalRange(95).popUpHeight(32).commitRange(34)
                .hitRadius(2.5).maxFlightTime(360)             // slow but LONG-legged
                .build();
    }

    @Test
    void cruisesSlowAndDivesFast() {
        MissileConfig config = owaConfig();
        assertEquals(20.0, config.terminalSpeed(), 0.1, "cruise equilibrium should be ~20 b/s");

        FlightController controller = LaunchScenario.coldLaunch(
                new Vec3(0, GROUND + 1, 0), new Vec3(300, GROUND, 0),
                new FlatTerrain(GROUND), config);
        double maxCruiseSpeed = 0;
        while (!controller.status().isTerminal()) {
            controller.step(DT);
            if ("cruise".equalsIgnoreCase(controller.currentPhaseName())
                    || controller.currentPhaseName().toLowerCase(java.util.Locale.ROOT).contains("cruise")) {
                maxCruiseSpeed = Math.max(maxCruiseSpeed, controller.state().speed());
            }
        }
        assertEquals(FlightStatus.HIT, controller.status(), "the slow airframe still strikes");
        double impactSpeed = controller.state().speed();
        assertTrue(maxCruiseSpeed < 26, "cruise should stay slow, peaked at " + maxCruiseSpeed);
        assertTrue(impactSpeed > 1.5 * config.terminalSpeed(),
                "the dive should arrive much faster than cruise: " + impactSpeed);
    }
}
