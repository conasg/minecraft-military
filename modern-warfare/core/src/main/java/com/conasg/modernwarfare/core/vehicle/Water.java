package com.conasg.modernwarfare.core.vehicle;

/** The surface of the water round a boat, which need not be level: a river comes down in steps, and the sea has waves. */
@FunctionalInterface
public interface Water {

    Water NONE = (x, z) -> Double.NEGATIVE_INFINITY;

    /** How high the surface is here, or negative infinity where there is no water. */
    double at(double x, double z);

    /** The same water with waves on it, as they stand at this moment. */
    default Water rough(double seconds, double strength) {
        return strength <= 0 ? this : (x, z) -> at(x, z) + Waves.height(x, z, seconds) * strength;
    }
}
