package com.conasg.overpressure.core.physics;

/**
 * Characteristic radii (all in Minecraft blocks, already scaled by {@code worldScale})
 * derived analytically from a {@link com.conasg.overpressure.core.spec.BlastSpec}.
 */
public record BlastRadii(
        double fireballRadius,
        double craterRadiusSoil,
        double craterDepthSoil,
        double craterRadiusStone,
        double craterDepthStone,
        double heavyStructuralRadius,
        double moderateStructuralRadius,
        double lethalOpenRadius,
        double concussionRadius,
        double fragileGlassRadius,
        double thermalIgnitionRadius,
        double flashBlindnessRadius,
        double plumeHeight,
        double visualRange) {}
