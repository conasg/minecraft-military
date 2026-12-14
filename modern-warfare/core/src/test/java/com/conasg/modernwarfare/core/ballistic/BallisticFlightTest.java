package com.conasg.modernwarfare.core.ballistic;

import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.terrain.FlatTerrain;
import com.conasg.modernwarfare.core.warhead.ImpactContext;
import com.conasg.modernwarfare.core.warhead.ImpactReport;
import com.conasg.modernwarfare.core.warhead.Warhead;
import com.conasg.modernwarfare.core.warhead.WarheadRegistry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Flight-model behaviours the integration layer leans on: deterministic mid-flight restore (the
 * virtual-midcourse despawn/respawn handoff), the terminal-airspace flag, boost climbing, and the
 * proximity fuze on a ballistic arc.
 */
class BallisticFlightTest {

    private static final double GROUND = 64.0;

    private final BallisticConfig config = BallisticConfig.defaults();
    private final Vec3 launch = new Vec3(0, GROUND + 1, 0);
    private final Vec3 target = new Vec3(700, GROUND, 0);

    private BallisticMissile launched(Warhead warhead) {
        BallisticSolver.Solution sol = BallisticSolver.solve(launch, target, config).orElseThrow();
        return new BallisticMissile(config, warhead, new FlatTerrain(GROUND), target,
                sol.loftRad(), sol.azimuthRad(), launch);
    }

    private static void flyOut(BallisticMissile missile) {
        for (int i = 0; i < 80 * 120 && !missile.status().isTerminal(); i++) {
            missile.step(BallisticSolver.DT);
        }
    }

    /** The rooftop bug: a contact round whose aim point floats above the real terrain (a roof
     * column's height carried over open ground) must NOT burst mid-air as it passes the point —
     * it flies through and detonates on the actual surface under it. */
    @Test
    void contactRoundIgnoresAFloatingAimPointAndDetonatesOnTheGround() {
        Vec3 floating = new Vec3(700, GROUND + 36, 0); // "roof height", but the terrain is at GROUND
        BallisticSolver.Solution sol = BallisticSolver.solve(launch, floating, config).orElseThrow();
        BallisticMissile rocket = new BallisticMissile(config, WarheadRegistry.defaultWarhead(),
                new FlatTerrain(GROUND), floating, sol.loftRad(), sol.azimuthRad(), launch);
        flyOut(rocket);
        assertTrue(rocket.status().isTerminal(), "rocket never came down");
        assertEquals(GROUND, rocket.impactPoint().y(), 1e-9,
                "detonation must be on the surface, not at the floating aim point");
    }

    @Test
    void restoredMidFlightContinuesDeterministically() {
        BallisticMissile original = launched(WarheadRegistry.defaultWarhead());
        // Fly 10 s — well past burnout, into midcourse.
        for (int i = 0; i < 800; i++) {
            original.step(BallisticSolver.DT);
        }
        assertEquals(BallisticMissile.Phase.MIDCOURSE, original.phase());
        MissileState snapshot = original.state();
        double elapsed = original.totalTime();

        BallisticMissile restored = new BallisticMissile(config, WarheadRegistry.defaultWarhead(),
                new FlatTerrain(GROUND), target, original.loftRad(), original.azimuthRad(),
                snapshot, elapsed);
        flyOut(original);
        flyOut(restored);

        assertEquals(FlightStatus.HIT, original.status());
        assertEquals(FlightStatus.HIT, restored.status());
        assertTrue(original.impactPoint().distance(restored.impactPoint()) < 1e-6,
                "restored flight diverged: " + original.impactPoint() + " vs " + restored.impactPoint());
    }

    @Test
    void climbsThroughBoostAndEntersTerminalAirspaceOnTheWayDown() {
        BallisticMissile missile = launched(WarheadRegistry.defaultWarhead());
        boolean sawTerminalAirspace = false;
        double previousY = missile.state().position().y();
        while (!missile.status().isTerminal()) {
            missile.step(BallisticSolver.DT);
            if (missile.phase() == BallisticMissile.Phase.BOOST) {
                assertTrue(missile.state().position().y() >= previousY - 1e-9, "sank during boost");
            }
            previousY = missile.state().position().y();
            sawTerminalAirspace |= missile.inTerminalAirspace();
        }
        assertTrue(sawTerminalAirspace, "never flagged terminal airspace before impact");
        assertTrue(missile.maxAltitude() > GROUND + config.reentryHandoff(),
                "apogee should clear the reentry-handoff band");
    }

    @Test
    void fuzedWarheadBurstsAboveTheGround() {
        Warhead fuzed = new Warhead() {
            @Override
            public String id() {
                return "test_fuzed";
            }

            @Override
            public ImpactReport detonate(ImpactContext ctx) {
                return WarheadRegistry.defaultWarhead().detonate(ctx);
            }

            @Override
            public double fuzeHeight() {
                return 12.0;
            }
        };
        BallisticMissile missile = launched(fuzed);
        flyOut(missile);
        assertEquals(FlightStatus.HIT, missile.status(), "fuzed arc should still count as a hit");
        assertTrue(missile.impactPoint().y() > GROUND + 2,
                "burst at y=" + missile.impactPoint().y() + " — expected an air burst");
    }

    @Test
    void marvExecutesVisibleLateralSTurnDuringReentryAndStillHitsTarget() {
        BallisticMissile missile = launched(WarheadRegistry.defaultWarhead());
        missile.enableMarv(777L);

        double maxPosLat = 0.0;
        double maxNegLat = 0.0;
        while (!missile.status().isTerminal()) {
            missile.step(BallisticSolver.DT);
            if (missile.inTerminalAirspace()) {
                double z = missile.state().position().z(); // launch->target is along +X, so Z is lateral!
                if (z > maxPosLat) maxPosLat = z;
                if (z < maxNegLat) maxNegLat = z;
            }
        }
        double majorLobe = Math.max(maxPosLat, -maxNegLat);
        double counterLobe = Math.min(maxPosLat, -maxNegLat);
        assertTrue(majorLobe >= 14.0 && counterLobe >= 8.0,
                String.format("MaRV must execute a visible bidirectional S-turn during reentry (+lat=%.1f, -lat=%.1f)",
                        maxPosLat, maxNegLat));
        assertEquals(FlightStatus.HIT, missile.status(),
                "MaRV must converge cleanly back onto its target after evasive maneuvers");
        double miss = Math.hypot(
                missile.impactPoint().x() - target.x(),
                missile.impactPoint().z() - target.z());
        assertTrue(miss <= config.hitRadius(),
                "MaRV terminal miss must stay within hitRadius, got " + miss);
    }
}
