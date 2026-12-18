package com.conasg.overpressure.core;

import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.sim.CraterGeologyPlanner;
import com.conasg.overpressure.core.sim.CraterRaytracer;
import com.conasg.overpressure.core.sim.WavefrontSolver;
import com.conasg.overpressure.core.spec.BlastProfile;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.world.ArrayVoxelWorld;
import com.conasg.overpressure.core.world.VoxelMaterial;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Repeatable pure-Java solver performance guardrails ensuring off-thread Overpressure solvers
 * remain fast and well-bounded on realistic blast volumes.
 */
class BlastSolverPerformanceTest {

    @Test
    void mediumHeBlastSolversFinishWellUnderLatencyBudget() {
        ArrayVoxelWorld world = new ArrayVoxelWorld(-48, 0, -48, 97, 97, 97);
        world.fill(-48, 0, -48, 48, 62, 48, VoxelMaterial.STONE);
        world.fill(-48, 63, -48, 48, 63, 48, VoxelMaterial.DIRT);
        // Scatter 40 glass windows across a ring
        for (int i = 0; i < 40; i++) {
            double ang = (Math.PI * 2.0 * i) / 40.0;
            int gx = (int) Math.round(Math.cos(ang) * 18.0);
            int gz = (int) Math.round(Math.sin(ang) * 18.0);
            world.set(gx, 65, gz, VoxelMaterial.GLASS_PANE);
        }

        BlastSpec spec = BlastSpec.builder(new Vec3(0.5, 64.1, 0.5))
                .energyMJ(1_700.0)
                .profile(BlastProfile.HIGH_EXPLOSIVE)
                .worldScale(0.35)
                .seed(42L)
                .build();

        // Warmup once so JIT compilation doesn't skew timing
        CraterRaytracer.TraceResult warmCrater = CraterRaytracer.trace(world, spec);
        WavefrontSolver warmWf = WavefrontSolver.solve(world, spec);
        assertFalse(warmCrater.destroyedBlocks().isEmpty());
        assertFalse(warmWf.findFragileBlocks(world).isEmpty());

        long t0 = System.nanoTime();
        CraterRaytracer.TraceResult crater = CraterRaytracer.trace(world, spec);
        CraterGeologyPlanner.GeologyResult geology = CraterGeologyPlanner.plan(world, spec, crater);
        WavefrontSolver wf = WavefrontSolver.solve(world, spec);
        var fragile = wf.findFragileBlocks(world);
        long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;

        assertFalse(crater.destroyedBlocks().isEmpty());
        assertNotNull(geology);
        assertTrue(fragile.size() >= 20, "Expected >=20 glass panes shattered, got " + fragile.size());
        assertTrue(elapsedMs < 1_000L,
                "Expected full 1,700 MJ crater + geology + wavefront + fragile solve under 1,000ms, took " + elapsedMs + "ms");
    }

    @Test
    void tacticalNuclearBlastSolversFinishWellUnderLatencyBudget() {
        ArrayVoxelWorld world = new ArrayVoxelWorld(-96, 0, -96, 193, 129, 193);
        world.fill(-96, 0, -96, 96, 62, 96, VoxelMaterial.STONE);
        world.fill(-96, 63, -96, 96, 63, 96, VoxelMaterial.DIRT);
        for (int i = 0; i < 64; i++) {
            double ang = (Math.PI * 2.0 * i) / 64.0;
            int gx = (int) Math.round(Math.cos(ang) * 52.0);
            int gz = (int) Math.round(Math.sin(ang) * 52.0);
            world.set(gx, 65, gz, VoxelMaterial.GLASS_PANE);
        }

        BlastSpec spec = BlastSpec.builder(new Vec3(0.5, 64.1, 0.5))
                .energyMJ(41_840_000.0) // 10 kt tactical nuke
                .profile(BlastProfile.TACTICAL_NUCLEAR)
                .worldScale(0.35)
                .maxEffectRadiusBlocks(96.0)
                .seed(1337L)
                .build();

        // Warmup once
        CraterRaytracer.trace(world, spec);
        WavefrontSolver.solve(world, spec);

        long t0 = System.nanoTime();
        CraterRaytracer.TraceResult crater = CraterRaytracer.trace(world, spec);
        CraterGeologyPlanner.GeologyResult geology = CraterGeologyPlanner.plan(world, spec, crater);
        WavefrontSolver wf = WavefrontSolver.solve(world, spec);
        var fragile = wf.findFragileBlocks(world);
        long elapsedMs = (System.nanoTime() - t0) / 1_000_000L;

        assertTrue(crater.destroyedBlocks().size() > 1_000,
                "Expected substantial nuclear crater, got " + crater.destroyedBlocks().size() + " blocks");
        assertNotNull(geology);
        assertTrue(fragile.size() >= 32, "Expected >=32 glass panes shattered, got " + fragile.size());
        assertTrue(elapsedMs < 2_500L,
                "Expected full 10 kt nuclear crater + geology + wavefront + fragile solve under 2,500ms, took " + elapsedMs + "ms");
    }
}
