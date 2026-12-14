package com.conasg.modernwarfare.core.flight;

import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sim.LaunchScenario;
import com.conasg.modernwarfare.core.sim.SimHarness;
import com.conasg.modernwarfare.core.sim.SimResult;
import com.conasg.modernwarfare.core.terrain.FlatTerrain;
import com.conasg.modernwarfare.core.terrain.TerrainSampler;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The headline M0 property, asserted on a distribution rather than a single launch: sweep a
 * grid of launch attitudes (speed × flight-path angle) through the acquisition phase, from a
 * <b>low</b> altitude (just clear of the tube), and check the recover-vs-crash envelope is
 * physically sensible. A bad launch failing is correct output, not a bug.
 *
 * <p>The envelope is governed by two effects together — exactly what the realism constraints
 * intend:
 * <ul>
 *   <li><b>Turn authority scales with airspeed.</b> A slow, nose-down missile can't generate
 *       the lateral force to pull level before it digs in → it crashes.</li>
 *   <li><b>Sink rate vs available altitude.</b> A very fast, steeply-diving missile sinks
 *       faster than its g-limit can arrest in the height available → it also crashes.</li>
 *   <li>Anything launched level or climbing always recovers, at any speed.</li>
 * </ul>
 * So the failures cluster in the nose-down region (the slow corner and the fast-steep corner),
 * and the whole upper half of the envelope is safe — which is the "convincing" behaviour we want.
 */
class AcquisitionEnvelopeTest {

    private static final double DT = 1.0 / 80.0;
    private static final double GROUND = 0.0;
    private static final double LAUNCH_ALT = 8.0;   // low: just cleared the launcher
    private static final double WINDOW = 5.0;       // watch only the acquisition transient

    private final MissileConfig config = MissileConfig.defaults();
    private final TerrainSampler terrain = new FlatTerrain(GROUND);
    // Target far downrange so a recovered missile is still cruising (not yet diving) at the
    // end of the window — i.e. "didn't crash" cleanly means "recovered".
    private final Vec3 target = new Vec3(2000, GROUND, 0);

    /** True if the missile crashed within the acquisition window. */
    private boolean crashesInWindow(double speed, double pitchDeg) {
        double pitch = Math.toRadians(pitchDeg);
        Vec3 vel = new Vec3(speed * Math.cos(pitch), speed * Math.sin(pitch), 0);
        FlightController fc = LaunchScenario.airborne(
                new Vec3(0, LAUNCH_ALT, 0), vel, target, terrain, config);
        SimResult r = SimHarness.runFor(fc, DT, WINDOW);
        return r.crashed();
    }

    @Test
    void levelOrClimbingLaunchesAlwaysRecover() {
        for (double pitch : new double[]{0, 20, 40, 60, 80}) {
            for (double speed : new double[]{4, 8, 16, 28, 40, 50}) {
                assertFalse(crashesInWindow(speed, pitch),
                        "expected recovery (level/climbing) at speed=" + speed + " pitch=" + pitch);
            }
        }
    }

    @Test
    void steepDiveFromLowAltitudeAlwaysCrashes() {
        // Pointed nearly straight down with no altitude to recover in: fails at every speed —
        // the slow ones can't steer out, the fast ones sink too quickly to arrest.
        for (double speed : new double[]{4, 12, 20, 36, 50}) {
            assertTrue(crashesInWindow(speed, -80),
                    "expected crash on a near-vertical dive at speed=" + speed);
        }
    }

    @Test
    void slowAndNoseDownCrashes() {
        // The classic low-turn-authority failure: too slow to pull the nose up in time.
        for (double pitch : new double[]{-40, -60, -80}) {
            assertTrue(crashesInWindow(4, pitch),
                    "expected crash for a slow nose-down launch at pitch=" + pitch);
        }
        for (double pitch : new double[]{-60, -80}) {
            assertTrue(crashesInWindow(8, pitch),
                    "expected crash for a slow nose-down launch at pitch=" + pitch);
        }
    }

    @Test
    void theEnvelopeHasBothOutcomes() {
        int crashed = 0;
        int recovered = 0;
        for (double speed = 4; speed <= 50; speed += 2) {
            for (double pitch = -85; pitch <= 85; pitch += 10) {
                if (crashesInWindow(speed, pitch)) {
                    crashed++;
                } else {
                    recovered++;
                }
            }
        }
        // Both regions well-populated: a real envelope, not all-or-nothing.
        assertTrue(crashed > 10, "expected a populated crash region, got " + crashed);
        assertTrue(recovered > 50, "expected a populated recovery region, got " + recovered);
    }
}
