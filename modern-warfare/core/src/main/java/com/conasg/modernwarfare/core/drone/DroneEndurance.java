package com.conasg.modernwarfare.core.drone;

/** Pure flight-battery consumption for one powered simulation step. */
public final class DroneEndurance {

    private DroneEndurance() {
    }

    public static float remainingAfterTick(float charge, DroneInputs inputs, double batterySeconds,
                                           double dt, double manoeuvreDrainFactor) {
        double demand = Math.max(Math.abs(inputs.pitch()),
                Math.max(Math.abs(inputs.roll()), Math.abs(inputs.climb())));
        double drain = (dt / batterySeconds) * (1.0 + manoeuvreDrainFactor * demand);
        return (float) Math.max(0, Math.min(1, charge - drain));
    }
}
