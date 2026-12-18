package com.conasg.overpressure.core;

import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.sim.CraterRaytracer;
import com.conasg.overpressure.core.spec.BlastProfile;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;
import com.conasg.overpressure.core.world.ArrayVoxelWorld;
import com.conasg.overpressure.core.world.VoxelMaterial;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Contact-fuzed hits reported 1-2 blocks above the ground must still crater the ground beneath. */
class CraterSeatingTest {

    private static ArrayVoxelWorld dirtWorld() {
        ArrayVoxelWorld world = new ArrayVoxelWorld(-30, 40, -30, 61, 64, 61);
        world.fill(-30, 40, -30, 30, 60, 30, VoxelMaterial.STONE);
        world.fill(-30, 61, -30, 30, 63, 30, VoxelMaterial.DIRT);
        return world;
    }

    private static int carved(double originY) {
        BlastSpec he = BlastSpec.builder(new Vec3(0.5, originY, 0.5))
                .energyMJ(657.0).profile(BlastProfile.HIGH_EXPLOSIVE).burstGeometry(BurstGeometry.SURFACE).build();
        return CraterRaytracer.trace(dirtWorld(), he).destroyedBlocks().size();
    }

    @Test
    void hoveringSurfaceBurstCratersLikeAGroundContactBurst() {
        int onGround = carved(64.1);
        assertTrue(onGround > 0, "baseline surface burst must crater");
        assertEquals(onGround, carved(65.6), "1.5 blocks up must seat onto the ground");
        assertEquals(onGround, carved(66.0), "1.9 blocks up must seat onto the ground");
    }

    @Test
    void trueAirburstIsNotSeated() {
        BlastSpec high = BlastSpec.builder(new Vec3(0.5, 64.1 + 30.0, 0.5))
                .energyMJ(657.0).profile(BlastProfile.HIGH_EXPLOSIVE).burstGeometry(BurstGeometry.SURFACE).build();
        assertEquals(0, CraterRaytracer.trace(dirtWorld(), high).destroyedBlocks().size(),
                "a burst far above the seat window keeps its real (crater-free) height");
    }

    @Test
    void serverCapsClampRadiusAndDisableTerrainDestruction() {
        BlastSpec spec = BlastSpec.builder(new Vec3(0.5, 64.1, 0.5))
                .energyMJ(1_700.0)
                .profile(BlastProfile.HIGH_EXPLOSIVE)
                .destroysTerrain(true)
                .maxEffectRadiusBlocks(200.0)
                .build();
        BlastSpec capped = spec.withServerCaps(false, 48.0);
        assertEquals(false, capped.destroysTerrain());
        assertEquals(48.0, capped.maxEffectRadiusBlocks(), 1e-6);
        assertEquals(0, CraterRaytracer.trace(dirtWorld(), capped).destroyedBlocks().size());
    }
}
