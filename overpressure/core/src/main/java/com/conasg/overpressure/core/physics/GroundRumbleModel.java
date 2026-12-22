package com.conasg.overpressure.core.physics;

import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;

/**
 * Ground-borne shaking from a surface detonation, as felt by someone sheltering in rock. It travels
 * faster than sound, so it arrives before the air blast, and walls do not muffle it.
 */
public final class GroundRumbleModel {

    /** Seismic wave speed through soil and weathered rock (blocks per second). */
    public static final double WAVE_SPEED = 2600.0;

    private static final double AIRBURST_COUPLING = 0.45;
    private static final double IMPERCEPTIBLE = 0.05;

    private GroundRumbleModel() {}

    public static double arrivalSeconds(double distBlocks) {
        return Math.max(0.0, distBlocks) / WAVE_SPEED;
    }

    /**
     * Felt intensity {@code [0..1]}.
     *
     * @param shelter {@code 0} standing in the open (the air blast dominates) to {@code 1} deep in rock
     */
    public static double strength(BlastSpec spec, double distBlocks, double shelter) {
        double reach = 1.6 * Math.cbrt(Math.max(0.0, spec.tntEquivalentKg()))
                * (spec.worldScale() / BlastSpec.DEFAULT_WORLD_SCALE);
        if (spec.burstGeometry() instanceof BurstGeometry.Airburst) {
            reach *= AIRBURST_COUPLING;
        }
        double felt = Math.min(1.0, Math.pow(reach / Math.max(1.0, distBlocks), 1.1));
        double s = felt * Math.max(0.0, Math.min(1.0, shelter));
        return s < IMPERCEPTIBLE ? 0.0 : s;
    }

    /** How long the shaking rolls on (seconds). */
    public static double durationSeconds(BlastSpec spec) {
        return Math.min(6.0, 1.2 + 0.055 * Math.cbrt(Math.max(0.0, spec.tntEquivalentKg())));
    }
}
