package com.conasg.acoustics.core;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class TerrainReflectorAndSlapBackTest {

    @Test
    void unloadedChunksAreSkippedAndNeverProbedBeyondBoundary() {
        AtomicInteger maxQueriedDist = new AtomicInteger(0);
        // Only columns within 70 blocks of listener are loaded; everything further is UNLOADED.
        HeightQuery loadedRadiusOnly = (x, z) -> {
            int d = (int) Math.round(Math.hypot(x, z));
            maxQueriedDist.accumulateAndGet(d, Math::max);
            if (d > 70) {
                return HeightQuery.UNLOADED;
            }
            return 64; // flat plains inside loaded zone
        };

        TerrainReflectorMap map = TerrainReflectorMap.scan(0.0, 64.0, 0.0, loadedRadiusOnly);

        assertEquals(0, map.reflectorCount(), "Flat plains should not register terrain reflectors");
        assertTrue(map.loadedSamples() > 0);
        assertTrue(map.skippedUnloadedSamples() > 0);
        // Once the first unloaded ring (86 blocks) returns UNLOADED, outer rings (114, 146, 182) must NOT be queried!
        assertTrue(maxQueriedDist.get() <= 92,
                "Scanner must stop advancing along a sector once UNLOADED is hit; max queried=" + maxQueriedDist.get());
    }

    @Test
    void cliffBehindListenerProducesOppositeBearingSlapBackWithExactRoundTripDelay() {
        // Listener at (0, 64, 0).
        // Huge sheer stone cliff wall behind listener at X <= -58 (West, bearing ~270 deg), rising to Y = 110.
        // Source is 1,200 blocks East at (+1200, 64, 0) (in unloaded chunks!).
        HeightQuery cliffWest = (x, z) -> {
            if (Math.hypot(x, z) > 160) {
                return HeightQuery.UNLOADED;
            }
            return x <= -58 ? 110 : 64;
        };

        TerrainReflectorMap map = TerrainReflectorMap.scan(0.0, 64.0, 0.0, cliffWest);
        assertTrue(map.reflectorCount() > 0, "Should detect the western cliff wall");

        AcousticEventSpec distantBlast = AcousticEventSpec.explosion(1_200.0, 64.0, 0.0, 500.0, 99L);
        List<ReflectionTap> taps = SlapBackSolver.solve(distantBlast, 0.0, 64.0, 0.0, map, 4);

        assertFalse(taps.isEmpty(), "Distant blast should produce a slap-back echo from the western cliff");
        ReflectionTap primary = taps.getFirst();

        // Source is East (+X, bearing 90 deg), so reflection must come from the opposite side: West (-X, bearing ~270 deg)
        assertTrue(primary.reflectionX() < -40.0, "Primary bounce should lie on the western cliff");
        assertTrue(Math.abs(primary.bearingDeg() - 270.0) < 25.0,
                "Expected opposite bearing ~270 deg, got " + primary.bearingDeg());

        // Verify exact physical round-trip extra delay = (|S - R| + |R - L| - |S - L|) / 343.0
        double dDirect = distantBlast.distanceTo(0.0, 64.0, 0.0);
        double dSR = Math.hypot(
                Math.hypot(1200.0 - primary.reflectionX(), 64.0 - primary.reflectionY()),
                0.0 - primary.reflectionZ());
        double dRL = Math.hypot(
                Math.hypot(primary.reflectionX(), primary.reflectionY() - 64.0),
                primary.reflectionZ());
        double expectedDelay = (dSR + dRL - dDirect) / AcousticPhysics.SPEED_OF_SOUND;
        assertEquals(expectedDelay, primary.extraDelaySeconds(), 1e-5);
        assertTrue(primary.extraDelaySeconds() >= SlapBackSolver.MIN_EXTRA_DELAY_SEC);
        assertTrue(primary.extraDelaySeconds() <= SlapBackSolver.MAX_EXTRA_DELAY_SEC);

        // Reflection must be strictly darker (lower cutoff) than the direct arrival
        assertTrue(primary.lowPassCutoffHz() < AcousticPhysics.atmosphericCutoffHz(dDirect));
    }

    @Test
    void canyonWallsProduceMultipleAngularlyDistinctReflections() {
        // Listener in a North-South canyon: tall cliffs on East (X >= 55) and West (X <= -55),
        // plus a northern ridge (Z <= -85). Source is 600 blocks South (Z = +600).
        HeightQuery canyon = (x, z) -> {
            if (x >= 55 || x <= -55 || z <= -85) {
                return 115;
            }
            return 64;
        };

        TerrainReflectorMap map = TerrainReflectorMap.scan(0.0, 64.0, 0.0, canyon);
        AcousticEventSpec blast = AcousticEventSpec.explosion(0.0, 64.0, 600.0, 1_000.0, 7L);
        List<ReflectionTap> taps = SlapBackSolver.solve(blast, 0.0, 64.0, 0.0, map, 4);

        assertTrue(taps.size() >= 2, "Canyon should produce multiple distinct echoes, got " + taps.size());
        for (int i = 0; i < taps.size(); i++) {
            for (int j = i + 1; j < taps.size(); j++) {
                double diff = Math.abs(taps.get(i).bearingDeg() - taps.get(j).bearingDeg());
                if (diff > 180.0) diff = 360.0 - diff;
                assertTrue(diff >= SlapBackSolver.MIN_ANGULAR_SEPARATION_DEG - 1e-6,
                        "Reflection taps must maintain angular separation, got " + diff);
            }
        }
    }
}
