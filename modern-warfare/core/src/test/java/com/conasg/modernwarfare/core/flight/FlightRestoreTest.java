package com.conasg.modernwarfare.core.flight;

import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sim.LaunchScenario;
import com.conasg.modernwarfare.core.terrain.FlatTerrain;
import com.conasg.modernwarfare.core.terrain.TerrainSampler;
import com.conasg.modernwarfare.core.warhead.WarheadRegistry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Mid-flight save/reload: a controller restored from a snapshot (the position/velocity, phase index,
 * and clocks the integration layer persists to entity NBT) continues identically to one that was
 * never interrupted. This is what lets a saved+reloaded cruise missile resume instead of going inert.
 */
class FlightRestoreTest {

    private static final double GROUND = 64.0;
    private static final double DT = 1.0 / 80;
    private final MissileConfig config = MissileConfig.defaults();
    private final TerrainSampler terrain = new FlatTerrain(GROUND);
    private final Vec3 launch = new Vec3(0, GROUND + 1, 0);
    private final Vec3 target = new Vec3(400, GROUND, 0);

    private FlightController fresh() {
        return LaunchScenario.coldLaunch(launch, target, terrain, config, WarheadRegistry.defaultWarhead());
    }

    @Test
    void restoredMidFlightContinuesDeterministically() {
        FlightController original = fresh();
        // Fly ~6 s — well past cold-eject and acquisition, into terrain-following cruise.
        for (int i = 0; i < 480; i++) {
            original.step(DT);
        }
        assertTrue(original.phaseIndex() >= 0, "should be past the opening phase");
        assertEquals(FlightStatus.FLYING, original.status(), "should still be airborne mid-flight");

        // Snapshot exactly what the entity persists, then rebuild a fresh controller and restore.
        MissileState snap = original.state();
        FlightController restored = fresh();
        restored.restore(snap, original.phaseIndex(), original.phaseTime(),
                original.totalTime(), original.maxAltitude());

        // Both fly to impact; the restored one must land in the same place.
        flyOut(original);
        flyOut(restored);

        assertEquals(FlightStatus.HIT, original.status());
        assertEquals(original.status(), restored.status(), "restored status diverged");
        assertTrue(original.impactPoint().distance(restored.impactPoint()) < 1e-6,
                "restored impact " + restored.impactPoint() + " != original " + original.impactPoint());
    }

    @Test
    void restoreResumesRatherThanRestarts() {
        // A controller restored mid-cruise keeps its phase index — it does not re-run the opening /
        // acquisition sequence (which would re-eject it from the saved position).
        FlightController original = fresh();
        for (int i = 0; i < 480; i++) {
            original.step(DT);
        }
        FlightController restored = fresh();
        restored.restore(original.state(), original.phaseIndex(), original.phaseTime(),
                original.totalTime(), original.maxAltitude());
        assertEquals(original.phaseIndex(), restored.phaseIndex());
        assertEquals(original.currentPhaseName(), restored.currentPhaseName());
        assertEquals(FlightStatus.FLYING, restored.status());
    }

    private static void flyOut(FlightController c) {
        for (int i = 0; i < 80 * 90 && !c.status().isTerminal(); i++) {
            c.step(DT);
        }
    }
}
