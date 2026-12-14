package com.conasg.overpressure.core.spec;

/**
 * Detonation height/burial geometry relative to the ground surface.
 * Governs crater coupling, Mach-stem overpressure reflection, and plume dirt entrainment.
 */
public sealed interface BurstGeometry permits BurstGeometry.Surface, BurstGeometry.Airburst, BurstGeometry.Subsurface {

    BurstGeometry SURFACE = new Surface();

    static BurstGeometry surface() {
        return SURFACE;
    }

    /** Detonated at {@code heightAboveGround} blocks above the local terrain surface. */
    static BurstGeometry airburst(double heightAboveGround) {
        return new Airburst(Math.max(0.0, heightAboveGround));
    }

    /** Detonated {@code burialDepth} blocks below the local terrain surface (tamped / bunker-buster). */
    static BurstGeometry subsurface(double burialDepth) {
        return new Subsurface(Math.max(0.0, burialDepth));
    }

    record Surface() implements BurstGeometry {}

    record Airburst(double heightAboveGround) implements BurstGeometry {}

    record Subsurface(double burialDepth) implements BurstGeometry {}
}
