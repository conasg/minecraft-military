package com.conasg.overpressure.core;

import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.sim.FuelAirField;
import com.conasg.overpressure.core.spec.BlastProfile;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.world.ArrayVoxelWorld;
import com.conasg.overpressure.core.world.VoxelMaterial;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FuelAirFieldTest {

    private static final double LETHAL_KPA = 115.0;

    /** Ground surface at y=64; a shaft 4 blocks east of the burst leads down to a tunnel running east. */
    private static ArrayVoxelWorld dugout() {
        ArrayVoxelWorld world = new ArrayVoxelWorld(-40, 40, -40, 81, 60, 81);
        world.fill(-40, 40, -40, 40, 63, 40, VoxelMaterial.STONE);
        world.fill(4, 60, 0, 4, 63, 0, VoxelMaterial.AIR);
        world.fill(4, 60, 0, 36, 61, 0, VoxelMaterial.AIR);
        return world;
    }

    private static BlastSpec warhead(double kg) {
        return BlastSpec.builder(new Vec3(0.5, 64.1, 0.5)).tntEquivalentKg(kg).profile(BlastProfile.THERMOBARIC).build();
    }

    @Test
    void openDugoutIsLethalNearTheEntranceAndEasesWithDepth() {
        FuelAirField f = FuelAirField.spread(dugout(), warhead(300));
        double foot = f.confinedPressureKPa(5.5, 60.5, 0.5);
        double middle = f.confinedPressureKPa(16.5, 60.5, 0.5);
        double deep = f.confinedPressureKPa(36.5, 60.5, 0.5);
        assertTrue(foot > LETHAL_KPA, "foot of the shaft, got " + foot);
        assertTrue(middle > 10.0 && middle < foot, "further in, got " + middle);
        assertEquals(0.0, deep, "too deep for the pressure to follow");
    }

    @Test
    void closedHatchKeepsEverythingOut() {
        ArrayVoxelWorld world = dugout();
        world.set(4, 63, 0, VoxelMaterial.REINFORCED_CONCRETE);
        FuelAirField f = FuelAirField.spread(world, warhead(300));
        assertEquals(0.0, f.confinedPressureKPa(5.5, 60.5, 0.5));
        assertFalse(f.mistReaches(4.5, 61.5, 0.5));
        assertEquals(0.0f, f.mistDensity(5.5, 60.5, 0.5, 1.0));
    }

    @Test
    void heavyWarheadReachesFurtherThanLight() {
        FuelAirField light = FuelAirField.spread(dugout(), warhead(60));
        FuelAirField heavy = FuelAirField.spread(dugout(), warhead(300));
        assertTrue(heavy.mistReach() > light.mistReach() * 1.5);
        assertTrue(heavy.confinedPressureKPa(10.5, 60.5, 0.5) > light.confinedPressureKPa(10.5, 60.5, 0.5));
    }

    @Test
    void mistSpreadsOutwardBeforeIgnition() {
        FuelAirField f = FuelAirField.spread(dugout(), warhead(300));
        assertEquals(0.0f, f.mistDensity(8.5, 64.5, 0.5, 0.05));
        assertTrue(f.mistDensity(8.5, 64.5, 0.5, 1.0) > 0.5f);
    }
}
